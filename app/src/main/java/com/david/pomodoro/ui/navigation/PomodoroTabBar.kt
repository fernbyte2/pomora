package com.david.pomodoro.ui.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.launch
import com.david.pomodoro.ui.glass.glassBackdrop
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * 底部悬浮 Tab 栏，尺寸/排版/手势参考 HyperModifier 的 MiuixFloatingTabBar：
 *
 * - 54dp 高胶囊容器，内容 padding 6dp/3dp
 * - **Stacked 布局**：26dp 图标在上，10sp 文字在下
 * - 选中指示器胶囊随拖动跟手，带速度拉伸；松手用弹簧回弹
 * - 支持在指示器上左右拖动切换 Tab
 */
object PomodoroTabBarDefaults {
    val Height = 54.dp
    val HorizontalContentPadding = 6.dp
    val VerticalContentPadding = 3.dp
    val IndicatorHorizontalOverflow = 3.dp
    val MaximumWidth = 380.dp
    val MaximumItemWidth = 80.dp
    val TabIconSize = 26.dp
    val ContainerShape: Shape = CircleShape
    val IndicatorShape: Shape = CircleShape

    fun barWidth(itemCount: Int, availableWidth: androidx.compose.ui.unit.Dp): androidx.compose.ui.unit.Dp =
        minOf(availableWidth, MaximumItemWidth * itemCount, MaximumWidth)
}

data class PomodoroTabItem(
    val key: String,
    val label: String,
    val icon: ImageVector
)

/**
 * 底部悬浮 Tab 栏实际占用的高度（含外距与手势条），页面用它做底部留白，
 * 避免内容/按钮被栏挡住。滚动页内容仍可经过栏下，磨砂效果不受影响。
 */
val LocalBottomBarInset = staticCompositionLocalOf { 0.dp }

@Composable
fun PomodoroTabBar(
    items: List<PomodoroTabItem>,
    selectedKey: String,
    onItemSelected: (PomodoroTabItem) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: LayerBackdrop? = null,
    containerColor: Color = MiuixTheme.colorScheme.surfaceContainer,
    /**
     * 页面正在被拖动时，pager 的分数页码（0.0 → 3.0）。
     *
     * 返回 null 表示「没有在滑」，指示器回到 [selectedKey] 对应的格子；
     * 返回数字则指示器直接跟到那个位置，横向滑动时 Tab 指示器跟着手指走，
     * 松手由弹簧收尾 —— Tab 栏和页面内容在视觉上是一个整体，而不是各动各的。
     */
    pageFraction: () -> Float? = { null },
) {
    if (items.isEmpty()) return

    val selectedIndex = items.indexOfFirst { it.key == selectedKey }.coerceAtLeast(0)
    val isDark = MiuixTheme.colorScheme.onSurface.luminance() > 0.5f
    val contentColor = if (isDark) Color.White else Color.Black
    val indicatorColor = if (isDark) {
        Color.White.copy(alpha = 0.13f)
    } else {
        Color.Black.copy(alpha = 0.075f)
    }
    val motion = remember { TabMotionState(selectedIndex) }
    val motionScope = rememberCoroutineScope()
    var panelDragOffsetPx by remember { mutableFloatStateOf(0f) }
    val panelOffset = remember { Animatable(0f) }

    LaunchedEffect(selectedIndex) {
        motion.syncExternalSelection(selectedIndex)
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        val barWidth = PomodoroTabBarDefaults.barWidth(items.size, maxWidth)
        val density = LocalDensity.current
        val contentWidth = barWidth - PomodoroTabBarDefaults.HorizontalContentPadding * 2
        val itemWidth = contentWidth / items.size
        val itemWidthPx = with(density) { itemWidth.toPx() }

        Box(
            modifier = Modifier
                .width(barWidth)
                .height(PomodoroTabBarDefaults.Height)
                .clip(PomodoroTabBarDefaults.ContainerShape)
        ) {
            // 玻璃层：drawBackdrop 采样背景 → onDrawSurface 叠半透明底色（与 HyperMusicCover 一致）。
            // 打开折射：胶囊边缘变成环形透镜 + 方向性高光，背后滚动的文字不会在边缘留残影。
            Box(
                modifier = Modifier
                    .width(barWidth)
                    .height(PomodoroTabBarDefaults.Height)
                    .glassBackdrop(
                        backdrop = backdrop,
                        shape = PomodoroTabBarDefaults.ContainerShape,
                        tint = containerColor,
                        blurRadiusDp = 24f,
                        refraction = true
                    )
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        horizontal = PomodoroTabBarDefaults.HorizontalContentPadding,
                        vertical = PomodoroTabBarDefaults.VerticalContentPadding
                    )
            ) {
            val stretch = floatingTabStretch(
                velocityPxPerSecond = motion.velocityPxPerSecond,
                itemWidthPx = itemWidthPx
            )
            val transformOriginX = floatingTabTransformOriginX(
                velocityPxPerSecond = motion.velocityPxPerSecond,
                stretch = stretch
            )

            // 指示器：跟手位移 + 速度拉伸
            Box(
                modifier = Modifier
                    .offset {
                        // 三路优先级：栏内拖动 > 页面滑动 > 选中态弹簧。
                        // 读在 layout 里，滑动时每帧只重排版这一块，不会引起整栏重组。
                        val fraction = if (motion.isDragging) null else pageFraction()
                        val position = if (fraction != null) {
                            fraction.coerceIn(0f, (items.size - 1).toFloat())
                        } else {
                            motion.visualPosition
                        }
                        IntOffset((itemWidthPx * position).roundToInt(), 0)
                    }
                    .width(itemWidth + PomodoroTabBarDefaults.IndicatorHorizontalOverflow * 2)
                    .fillMaxHeight()
                    .graphicsLayer {
                        scaleX = 1f + stretch
                        scaleY = 1f
                        transformOrigin = TransformOrigin(transformOriginX, 0.5f)
                    }
                    .clip(PomodoroTabBarDefaults.IndicatorShape)
                    .background(indicatorColor)
            )

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(items.size, itemWidthPx) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (!motion.isEnabled) return@awaitEachGesture

                            val indicatorStartPx = motion.visualPosition * itemWidthPx
                            if (down.position.x !in indicatorStartPx..(indicatorStartPx + itemWidthPx)) {
                                return@awaitEachGesture
                            }

                            motion.press()
                            val downX = down.position.x
                            val startPosition = motion.visualPosition
                            val velocityTracker = VelocityTracker()
                            velocityTracker.addPosition(down.uptimeMillis, down.position)
                            var dragging = false
                            var cancelled = false

                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null) {
                                    cancelled = true
                                    break
                                }
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                val totalDragPx = change.position.x - downX
                                if (!dragging && abs(totalDragPx) > viewConfiguration.touchSlop) {
                                    dragging = true
                                    motion.startDrag()
                                }
                                if (dragging) {
                                    change.consume()
                                    panelDragOffsetPx = totalDragPx
                                    motion.dragTo(
                                        positionInTabs = startPosition + totalDragPx / itemWidthPx,
                                        tabCount = items.size,
                                        velocityPxPerSecond = velocityTracker.calculateVelocity().x
                                    )
                                }
                                if (!change.pressed) break
                            }

                            if (dragging && !cancelled) {
                                val targetIndex = resolveTabTarget(
                                    position = motion.visualPosition,
                                    tabCount = items.size
                                )
                                motion.finishGesture(targetIndex)
                                motionScope.launch { motion.settleTo(targetIndex) }
                                onItemSelected(items[targetIndex])
                            } else {
                                motion.cancelGesture()
                                if (cancelled) {
                                    motionScope.launch { motion.settleTo(selectedIndex) }
                                }
                            }

                            val releasedOffset = panelDragOffsetPx
                            motionScope.launch {
                                panelOffset.snapTo(releasedOffset)
                                panelDragOffsetPx = 0f
                                panelOffset.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMedium,
                                        visibilityThreshold = 0.5f
                                    )
                                )
                            }
                        }
                    }
                    .selectableGroup(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEachIndexed { index, item ->
                    TabItemContent(
                        item = item,
                        selected = index == selectedIndex,
                        contentColor = contentColor,
                        onClick = { onItemSelected(item) },
                        modifier = Modifier
                            .width(itemWidth)
                            .fillMaxHeight()
                    )
                }
            }
            }
        }
    }
}

@Composable
private fun TabItemContent(
    item: PomodoroTabItem,
    selected: Boolean,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val animatedColor by animateColorAsState(
        targetValue = if (selected) contentColor else contentColor.copy(alpha = 0.55f),
        label = "tab_content_color"
    )
    val interactionSource = remember { MutableInteractionSource() }

    Column(
        modifier = modifier
            .clip(PomodoroTabBarDefaults.IndicatorShape)
            .selectable(
                selected = selected,
                role = Role.Tab,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 2.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = item.icon,
            contentDescription = item.label,
            tint = animatedColor,
            modifier = Modifier.size(PomodoroTabBarDefaults.TabIconSize)
        )
        Text(
            text = item.label,
            color = animatedColor,
            fontSize = 10.sp,
            lineHeight = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// --- 手势/动效工具（对齐 HyperModifier 的 FloatingTabMotion）---

private const val MAX_STRETCH = 0.18f
private const val FULL_STRETCH_TABS_PER_SECOND = 8f

internal fun floatingTabStretch(velocityPxPerSecond: Float, itemWidthPx: Float): Float {
    if (itemWidthPx <= 0f) return 0f
    val tabsPerSecond = abs(velocityPxPerSecond) / itemWidthPx
    return (tabsPerSecond / FULL_STRETCH_TABS_PER_SECOND * MAX_STRETCH).coerceIn(0f, MAX_STRETCH)
}

internal fun floatingTabTransformOriginX(velocityPxPerSecond: Float, stretch: Float): Float {
    if (stretch <= 0f || velocityPxPerSecond == 0f) return 0.5f
    val direction = if (velocityPxPerSecond > 0f) 1f else -1f
    val normalized = (stretch / MAX_STRETCH).coerceIn(0f, 1f)
    return (0.5f + direction * normalized * 0.35f).coerceIn(0.15f, 0.85f)
}

internal fun resolveTabTarget(position: Float, tabCount: Int): Int =
    position.roundToInt().coerceIn(0, tabCount - 1)

@Stable
private class TabMotionState(initialIndex: Int) {

    val position = Animatable(initialIndex.toFloat(), visibilityThreshold = 0.001f)
    private var directPosition: Float? by mutableStateOf(null)
    private var pendingCommittedIndex: Int? = null

    val visualPosition: Float
        get() = directPosition ?: position.value

    var isPressed by mutableStateOf(false)
        private set

    var isDragging by mutableStateOf(false)
        private set

    var velocityPxPerSecond by mutableFloatStateOf(0f)
        private set

    val isEnabled: Boolean
        get() = true

    fun press() {
        isPressed = true
    }

    fun startDrag() {
        directPosition = position.value
        isDragging = true
    }

    fun dragTo(positionInTabs: Float, tabCount: Int, velocityPxPerSecond: Float) {
        if (tabCount <= 0) return
        directPosition = positionInTabs.coerceIn(0f, (tabCount - 1).toFloat())
        this.velocityPxPerSecond = velocityPxPerSecond
    }

    fun finishGesture(targetIndex: Int) {
        pendingCommittedIndex = targetIndex
        isPressed = false
        isDragging = false
        velocityPxPerSecond = 0f
    }

    fun cancelGesture() {
        isPressed = false
        isDragging = false
        velocityPxPerSecond = 0f
        pendingCommittedIndex = null
    }

    suspend fun settleTo(index: Int) {
        directPosition?.let { dragged ->
            position.snapTo(dragged)
            directPosition = null
        }
        position.animateTo(
            targetValue = index.toFloat(),
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        )
    }

    suspend fun syncExternalSelection(index: Int) {
        if (isDragging) return
        if (pendingCommittedIndex == index) {
            pendingCommittedIndex = null
            return
        }
        pendingCommittedIndex = null
        if (abs(position.value - index) > 0.001f) {
            settleTo(index)
        }
    }
}
