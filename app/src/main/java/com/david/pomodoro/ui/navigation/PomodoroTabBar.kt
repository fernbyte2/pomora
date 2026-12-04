package com.david.pomodoro.ui.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.david.pomodoro.theme.isInMiuixDarkTheme
import com.david.pomodoro.ui.glass.Glass
import com.david.pomodoro.ui.glass.LocalBlurEnabled
import com.david.pomodoro.ui.util.HmcStyleTokens
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.NavigationBarDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.highlight.Highlight
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 底部悬浮模糊导航栏：
 * - 外观材质、圆角（50dp）、25dp 纹理模糊、`Highlight.GlassStrokeMiddleLight/Dark`、
 *   未选中透明度（0.4f）与无模糊实色 `surfaceContainer` 回退对齐 HyperMusicCover 默认悬浮导航栏；
 * - 完整保留 `pageFraction` 实时跟手、指示器按住左右拖动切页、速度拉伸与弹簧回位交互内核。
 */
object PomodoroTabBarDefaults {
    val Height: Dp = HmcStyleTokens.FloatingNavHeight
    val HorizontalOutsidePadding: Dp = 36.dp
    val HorizontalContentPadding: Dp = 6.dp
    val VerticalContentPadding: Dp = 4.dp
    val IndicatorHorizontalOverflow: Dp = 2.dp
    val MaximumWidth: Dp = 340.dp
    val MaximumItemWidth: Dp = 82.dp
    val TabIconSize: Dp = 25.dp
    val LabelFontSize = 11.sp
    val ContainerShape: Shape = RoundedCornerShape(HmcStyleTokens.FloatingNavCornerRadius)
    val IndicatorShape: Shape = CircleShape

    fun barWidth(itemCount: Int, availableWidth: Dp): Dp =
        minOf(availableWidth, MaximumItemWidth * itemCount, MaximumWidth)
}

data class PomodoroTabItem(
    val key: String,
    val label: String,
    val icon: ImageVector,
)

/**
 * 底部悬浮导航栏在一级页底部占用的安全留白高度，供列表与固定页留出净空。
 */
val LocalBottomBarInset = staticCompositionLocalOf { 0.dp }

private val FloatingNavShadowLight = Shadow(
    radius = 10.dp,
    color = Color.Black,
    alpha = 0.12f,
)

private val FloatingNavShadowDark = Shadow(
    radius = 10.dp,
    color = Color.Black,
    alpha = 0.24f,
)

@Composable
fun PomodoroTabBar(
    items: List<PomodoroTabItem>,
    selectedKey: String,
    onItemSelected: (PomodoroTabItem) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: LayerBackdrop? = null,
    isBlurEnabled: Boolean = LocalBlurEnabled.current,
    pageFraction: () -> Float? = { null },
) {
    if (items.isEmpty()) return

    val selectedIndex = items.indexOfFirst { it.key == selectedKey }.coerceAtLeast(0)
    val isDark = isInMiuixDarkTheme()
    val blurActive = isBlurEnabled && Glass.supportsBlur && backdrop != null

    val surfaceContainer = MiuixTheme.colorScheme.surfaceContainer
    val baseContentColor = MiuixTheme.colorScheme.onSurfaceContainer
    val indicatorColor = if (isDark) {
        Color.White.copy(alpha = 0.12f)
    } else {
        Color.Black.copy(alpha = 0.07f)
    }
    val floatingHighlight = remember(isDark) {
        if (isDark) Highlight.GlassStrokeMiddleDark else Highlight.GlassStrokeMiddleLight
    }
    val floatingShadow = if (isDark) FloatingNavShadowDark else FloatingNavShadowLight
    val blurColors = BlurDefaults.blurColors(
        blendColors = listOf(
            BlendColorEntry(
                color = surfaceContainer.copy(alpha = HmcStyleTokens.FloatingNavSurfaceAlpha),
            ),
        ),
    )

    val motion = remember { TabMotionState(selectedIndex) }
    val motionScope = rememberCoroutineScope()
    var panelDragOffsetPx by remember { mutableFloatStateOf(0f) }
    val panelOffset = remember { Animatable(0f) }

    LaunchedEffect(selectedIndex) {
        motion.syncExternalSelection(selectedIndex)
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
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
                .dropShadow(
                    shape = PomodoroTabBarDefaults.ContainerShape,
                    shadow = floatingShadow,
                )
                .then(
                    if (blurActive) {
                        Modifier.textureBlur(
                            backdrop = backdrop,
                            shape = PomodoroTabBarDefaults.ContainerShape,
                            blurRadius = HmcStyleTokens.FloatingNavBlurRadius,
                            colors = blurColors,
                            highlight = floatingHighlight,
                        )
                    } else {
                        // 关闭模糊或 API < 33 时使用不透明实色 surfaceContainer，杜绝半透明残影
                        Modifier.background(
                            color = surfaceContainer,
                            shape = PomodoroTabBarDefaults.ContainerShape,
                        )
                    }
                )
                .clip(PomodoroTabBarDefaults.ContainerShape),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        horizontal = PomodoroTabBarDefaults.HorizontalContentPadding,
                        vertical = PomodoroTabBarDefaults.VerticalContentPadding,
                    ),
            ) {
                val stretch = floatingTabStretch(
                    velocityPxPerSecond = motion.velocityPxPerSecond,
                    itemWidthPx = itemWidthPx,
                )
                val transformOriginX = floatingTabTransformOriginX(
                    velocityPxPerSecond = motion.velocityPxPerSecond,
                    stretch = stretch,
                )

                // 选中胶囊指示器：栏内拖拽 > Pager 横滑分数页码 > 弹簧落位
                Box(
                    modifier = Modifier
                        .offset {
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
                        .background(indicatorColor),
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
                                            velocityPxPerSecond = velocityTracker.calculateVelocity().x,
                                        )
                                    }
                                    if (!change.pressed) break
                                }

                                if (dragging && !cancelled) {
                                    val targetIndex = resolveTabTarget(
                                        position = motion.visualPosition,
                                        tabCount = items.size,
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
                                            visibilityThreshold = 0.5f,
                                        ),
                                    )
                                }
                            }
                        }
                        .selectableGroup(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items.forEachIndexed { index, item ->
                        TabItemContent(
                            item = item,
                            selected = index == selectedIndex,
                            baseContentColor = baseContentColor,
                            onClick = { onItemSelected(item) },
                            modifier = Modifier
                                .width(itemWidth)
                                .fillMaxHeight(),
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
    baseContentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val targetAlpha = when {
        isPressed && selected -> NavigationBarDefaults.SelectedPressedAlpha
        isPressed && !selected -> NavigationBarDefaults.UnselectedPressedAlpha
        selected -> 1f
        else -> HmcStyleTokens.NavUnselectedAlpha
    }
    val animatedColor by animateColorAsState(
        targetValue = baseContentColor.copy(alpha = baseContentColor.alpha * targetAlpha),
        label = "tab_content_color",
    )

    Column(
        modifier = modifier
            .clip(PomodoroTabBarDefaults.IndicatorShape)
            .selectable(
                selected = selected,
                role = Role.Tab,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 2.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
    ) {
        Icon(
            imageVector = item.icon,
            // 旁边已有可见文字标签，图标本身不再重复播报无障碍描述（与 Miuix NavigationBarItem 一致）
            contentDescription = null,
            tint = animatedColor,
            modifier = Modifier.size(PomodoroTabBarDefaults.TabIconSize),
        )
        Text(
            text = item.label,
            color = animatedColor,
            fontSize = PomodoroTabBarDefaults.LabelFontSize,
            lineHeight = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// --- 手势/动效工具 ---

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
                stiffness = Spring.StiffnessMediumLow,
            ),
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
