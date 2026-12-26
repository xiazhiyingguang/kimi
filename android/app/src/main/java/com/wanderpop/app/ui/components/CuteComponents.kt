package com.wanderpop.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Attractions
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DirectionsBike
import androidx.compose.material.icons.rounded.DirectionsBoat
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Hotel
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Luggage
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Train
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wanderpop.app.data.model.EventType
import com.wanderpop.app.ui.theme.AmberAccent
import com.wanderpop.app.ui.theme.AmberSoft
import com.wanderpop.app.ui.theme.CoralPrimary
import com.wanderpop.app.ui.theme.CoralSoft
import com.wanderpop.app.ui.theme.HairlineBorder
import com.wanderpop.app.ui.theme.InkPrimary
import com.wanderpop.app.ui.theme.InkSecondary
import com.wanderpop.app.ui.theme.InkTertiary
import com.wanderpop.app.ui.theme.MintAccent
import com.wanderpop.app.ui.theme.MintSoft
import com.wanderpop.app.ui.theme.PeriwinkleAccent
import com.wanderpop.app.ui.theme.PeriwinkleSoft
import com.wanderpop.app.ui.theme.RoseSoft
import com.wanderpop.app.ui.theme.SkyAccent
import com.wanderpop.app.ui.theme.SkySoft
import com.wanderpop.app.ui.theme.SurfaceSubtle
import com.wanderpop.app.ui.theme.SurfaceWhite

/**
 * 精致柔和卡片：纯净白底 + 0.8dp 极细柔边 + 轻盈环境投影
 */
@Composable
fun SoftCard(
    modifier: Modifier = Modifier,
    backgroundColor: Color = SurfaceWhite,
    cornerRadius: Dp = 20.dp,
    elevation: Dp = 6.dp,
    borderColor: Color = HairlineBorder,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && onClick != null) 0.985f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "softCardScale"
    )

    Surface(
        modifier = modifier.scale(scale),
        shape = shape,
        color = backgroundColor,
        shadowElevation = elevation,
        tonalElevation = 0.dp,
        border = BorderStroke(0.8.dp, borderColor)
    ) {
        val clickMod = if (onClick != null) {
            Modifier.clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
        } else Modifier
        Box(
            modifier = clickMod.padding(contentPadding),
            content = content
        )
    }
}

/**
 * 柔和主/次胶囊按钮（无粗黑边，仅使用精致色调和弹性微交互）
 */
@Composable
fun SoftPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    containerColor: Color = CoralPrimary,
    contentColor: Color = SurfaceWhite,
    enabled: Boolean = true,
    height: Dp = 40.dp
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "pillBtnScale"
    )

    Surface(
        modifier = modifier
            .height(height)
            .scale(scale),
        shape = RoundedCornerShape(999.dp),
        color = if (enabled) containerColor else SurfaceSubtle,
        shadowElevation = if (containerColor == CoralPrimary && enabled) 4.dp else 0.dp
    ) {
        Row(
            modifier = Modifier
                .clickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick
                )
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (enabled) contentColor else InkTertiary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = text,
                color = if (enabled) contentColor else InkTertiary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

/**
 * 轻盈筛选/标签胶囊（选中态反转为深靛灰，Airbnb 风格高级对比）
 */
@Composable
fun SoftFilterChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    unselectedBg: Color = SurfaceWhite
) {
    val bg by animateColorAsState(if (selected) InkPrimary else unselectedBg, label = "chipBg")
    val fg by animateColorAsState(if (selected) SurfaceWhite else InkPrimary, label = "chipFg")

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = bg,
        shadowElevation = if (selected) 4.dp else 2.dp,
        border = if (selected) null else BorderStroke(0.8.dp, HairlineBorder)
    ) {
        Row(
            modifier = Modifier
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(5.dp))
            }
            Text(
                text = text,
                color = fg,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            )
        }
    }
}

/**
 * 轻量色彩徽章（无边框，柔和浅底 + 同色系深字）
 */
@Composable
fun TonalBadge(
    text: String,
    backgroundColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(backgroundColor)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = textColor, modifier = Modifier.size(12.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(
            text = text,
            color = textColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/**
 * 精致圆形首字/昵称头像（告别粗糙系统 Emoji 堆砌，支持柔和渐变与在线绿点）
 */
@Composable
fun SoftAvatar(
    name: String,
    tintColor: Color,
    size: Dp = 32.dp,
    online: Boolean = false,
    borderColor: Color = SurfaceWhite,
    modifier: Modifier = Modifier
) {
    val initial = name.trim().firstOrNull()?.uppercase() ?: "W"
    Box(modifier = modifier.size(size)) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(tintColor, tintColor.copy(alpha = 0.72f))
                    )
                )
                .border(1.8.dp, borderColor, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initial,
                color = InkPrimary,
                fontSize = (size.value * 0.42f).sp,
                fontWeight = FontWeight.Bold
            )
        }
        if (online) {
            Box(
                modifier = Modifier
                    .size((size.value * 0.30f).dp.coerceIn(8.dp, 11.dp))
                    .align(Alignment.BottomEnd)
                    .clip(CircleShape)
                    .background(MintAccent)
                    .border(1.5.dp, SurfaceWhite, CircleShape)
            )
        }
    }
}

/**
 * 极简圆角输入框（替代笨重默认 OutlinedTextField）
 */
@Composable
fun SoftInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 5
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceSubtle)
            .border(0.8.dp, HairlineBorder, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 11.dp),
        contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart
    ) {
        if (value.isEmpty()) {
            Text(text = placeholder, color = InkTertiary, fontSize = 13.sp)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            textStyle = TextStyle(color = InkPrimary, fontSize = 14.sp, lineHeight = 20.sp),
            cursorBrush = SolidColor(CoralPrimary),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * iOS / Airbnb 风格分段控制器
 */
@Composable
fun SoftSegmentedControl(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceSubtle)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        tabs.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(11.dp),
                color = if (selected) SurfaceWhite else Color.Transparent,
                shadowElevation = if (selected) 2.dp else 0.dp
            ) {
                Box(
                    modifier = Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelect(idx) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) InkPrimary else InkSecondary
                    )
                }
            }
        }
    }
}

/**
 * 5-Tab 灵动底栏：
 * - 统一 WanderIcons 极简线性双色图标（未选线性描边，选中柔色填充）
 * - 弹性滑动背景胶囊（Spring 横向平滑跟随选中项）
 * - 图标选中弹性微抬 + Q 弹缩放动效，切页丝滑有质感
 */
@Composable
fun CleanBottomNavBar(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    unreadSocialCount: Int = 0,
    modifier: Modifier = Modifier
) {
    val labels = listOf("探索", "行程", "社交", "AI 搭子", "我的")

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = SurfaceWhite,
        shadowElevation = 10.dp,
        border = BorderStroke(0.6.dp, HairlineBorder)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            val slotWidth = maxWidth / labels.size
            val indicatorOffset by animateDpAsState(
                targetValue = slotWidth * selectedIndex,
                animationSpec = spring(
                    dampingRatio = 0.72f,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "navIndicatorSlide"
            )

            // 弹性滑块胶囊背景
            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(slotWidth)
                    .height(50.dp)
                    .padding(horizontal = 5.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(CoralSoft.copy(alpha = 0.85f))
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                labels.forEachIndexed { index, label ->
                    val selected = index == selectedIndex
                    val tint by animateColorAsState(
                        targetValue = if (selected) CoralPrimary else InkSecondary,
                        label = "navTint_$index"
                    )
                    val iconScale by animateFloatAsState(
                        targetValue = if (selected) 1.12f else 0.96f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium
                        ),
                        label = "navScale_$index"
                    )
                    val iconLift by animateDpAsState(
                        targetValue = if (selected) (-1.5).dp else 0.dp,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium
                        ),
                        label = "navLift_$index"
                    )

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onSelect(index) }
                    ) {
                        Box(
                            modifier = Modifier
                                .offset(y = iconLift)
                                .scale(iconScale)
                        ) {
                            when (index) {
                                0 -> WanderIcons.Explore(tint = tint, filled = selected, size = 22.dp)
                                1 -> WanderIcons.Trip(tint = tint, filled = selected, size = 22.dp)
                                2 -> WanderIcons.Social(tint = tint, filled = selected, size = 23.dp)
                                3 -> WanderIcons.SparkAi(tint = tint, filled = selected, size = 22.dp)
                                else -> WanderIcons.Profile(tint = tint, filled = selected, size = 22.dp)
                            }
                            if (index == 2 && unreadSocialCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .align(Alignment.TopEnd)
                                        .clip(CircleShape)
                                        .background(CoralPrimary)
                                        .border(1.2.dp, SurfaceWhite, CircleShape)
                                )
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = label,
                            fontSize = 10.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = tint,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * 15 类行程节点的专业矢量图标与柔色调映射
 */
fun EventType.visualStyle(): Triple<ImageVector, Color, Color> = when (this) {
    EventType.PLAY -> Triple(Icons.Rounded.Attractions, MintSoft, MintAccent)
    EventType.RESTAURANT -> Triple(Icons.Rounded.Restaurant, CoralSoft, CoralPrimary)
    EventType.HOTEL -> Triple(Icons.Rounded.Hotel, PeriwinkleSoft, PeriwinkleAccent)
    EventType.CUSTOM_HOTEL -> Triple(Icons.Rounded.Home, PeriwinkleSoft, PeriwinkleAccent)
    EventType.PLAIN -> Triple(Icons.Rounded.Flight, SkySoft, SkyAccent)
    EventType.TRAIN -> Triple(Icons.Rounded.Train, SkySoft, SkyAccent)
    EventType.BUS -> Triple(Icons.Rounded.DirectionsBus, AmberSoft, AmberAccent)
    EventType.SHIP -> Triple(Icons.Rounded.DirectionsBoat, SkySoft, SkyAccent)
    EventType.AUTOMOBILE -> Triple(Icons.Rounded.DirectionsCar, AmberSoft, AmberAccent)
    EventType.BICYCLE -> Triple(Icons.Rounded.DirectionsBike, MintSoft, MintAccent)
    EventType.WALKING -> Triple(Icons.Rounded.DirectionsWalk, MintSoft, MintAccent)
    EventType.TRANSPORT_OTHER -> Triple(Icons.Rounded.Explore, SkySoft, SkyAccent)
    EventType.LOCATION_OTHER -> Triple(Icons.Rounded.LocationOn, RoseSoft, CoralPrimary)
    EventType.CUSTOM -> Triple(Icons.Rounded.EditNote, AmberSoft, AmberAccent)
    EventType.UNKNOWN -> Triple(Icons.Rounded.AutoAwesome, PeriwinkleSoft, PeriwinkleAccent)
}

/**
 * 城市专属柔美渐变色（用于卡片头图与地图徽章，打造高级杂志感）
 */
fun destinationGradient(cityName: String): List<Color> = when {
    cityName.contains("大理") -> listOf(Color(0xFFD8EFFB), Color(0xFFE7F5EC))
    cityName.contains("厦门") -> listOf(Color(0xFFFFE4DC), Color(0xFFFFF1D6))
    cityName.contains("京都") -> listOf(Color(0xFFFCE4EC), Color(0xFFF3E8FD))
    cityName.contains("阿勒泰") -> listOf(Color(0xFFDDF2E6), Color(0xFFE5F0FB))
    cityName.contains("成都") -> listOf(Color(0xFFFFEDD8), Color(0xFFFCE6E4))
    cityName.contains("万宁") || cityName.contains("三亚") -> listOf(Color(0xFFD6F3F5), Color(0xFFE9F7DC))
    else -> listOf(Color(0xFFE9ECFC), Color(0xFFF7ECEF))
}

fun memberAvatarTint(index: Int): Color = when (index % 5) {
    0 -> Color(0xFFFFDDD6)
    1 -> Color(0xFFD4F1E5)
    2 -> Color(0xFFD9E9FA)
    3 -> Color(0xFFE7DFFC)
    else -> Color(0xFFFFEFC7)
}
