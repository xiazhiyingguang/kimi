package com.wanderpop.app.ui.buddy

import android.app.TimePickerDialog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val Pine = Color(0xff1893f6)
internal val Wash = Color(0xffe6f5ff)
internal val Hairline = Color(0xffd4e9f7)
private val HotCities = listOf("西安", "成都", "大理", "厦门", "杭州", "重庆", "北京", "上海")

@Composable
internal fun TripSegments(options: List<String>, selected: Int, choose: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Wash, RoundedCornerShape(14.dp)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEachIndexed { i, text ->
            val active = i == selected
            Box(
                Modifier.weight(1f)
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (active) Pine else Color.Transparent)
                    .clickable { choose(i) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Label(text, 13, if (active) Color.White else Ink, active, lines = 1)
            }
        }
    }
}

@Composable
internal fun WizardHeader(
    step: Int, // 0, 1, 2 or 3 (preview)
    busy: Boolean,
    onBack: () -> Unit,
    trailing: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .background(Milk)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Tool(Icons.Rounded.ChevronLeft, "返回", Color.White) { if (!busy) onBack() }
        if (step in 0..2) {
            Row(
                Modifier.weight(1f).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(3) { idx ->
                    Box(
                        Modifier.weight(1f)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    idx <= step -> Pine
                                    else -> Color(0xffcde4f5)
                                }
                            )
                    )
                }
            }
        } else {
            Label("行程预览", 18, Ink, true, Modifier.weight(1f).padding(start = 4.dp))
        }
        trailing()
    }
}

@Composable
private fun StepHeadline(title: String, subtitle: String) {
    Column(
        Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            title,
            color = Ink,
            fontSize = 27.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp,
        )
        Label(subtitle, 14, Gray)
    }
}

@Composable
private fun SurfaceCard(
    modifier: Modifier = Modifier,
    padding: Int = 18,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = Color.White,
        border = BorderStroke(1.dp, Hairline),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(padding.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}

@Composable
private fun QuickTile(
    label: String,
    icon: ImageVector,
    badge: String = "",
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .border(1.dp, Hairline, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box {
            Box(
                Modifier.size(36.dp).clip(CircleShape).background(Wash),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, Modifier.size(18.dp), Pine)
            }
            if (badge.isNotBlank()) {
                Box(
                    Modifier.align(Alignment.TopEnd)
                        .offset(x = 5.dp, y = (-3).dp)
                        .clip(CircleShape)
                        .background(Pine)
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Label(badge, 9, Color.White, true)
                }
            }
        }
        Label(label, 12, Ink, true, lines = 1)
    }
}

/**
 * Step 1 of 3 — 目的地与地点（Spacious, calm, search-first）
 */
@Composable
internal fun StepDestinationScreen(
    draft: TripDraft,
    suggestions: List<PlanStop>,
    loadingSuggestions: Boolean,
    unaddedSavedInCity: List<PlanStop>,
    onPickCity: () -> Unit,
    onSearchPlace: () -> Unit,
    onPickSaved: () -> Unit,
    onImportGuide: () -> Unit,
    onOpenHotSheet: () -> Unit,
    onOpenCustomSpot: () -> Unit,
    onOpenWorkshop: () -> Unit,
    onChange: (TripDraft) -> Unit,
) {
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        StepHeadline("想去哪儿玩？", "先定城市和心仪地点，不选也能直接按偏好配好")

        // Unified elevated capsule search bar (single clean elevation, no border-on-shadow)
        Row(
            Modifier.fillMaxWidth()
                .height(56.dp)
                .shadow(6.dp, RoundedCornerShape(18.dp), ambientColor = Color.Black.copy(.06f), spotColor = Color.Black.copy(.06f))
                .clip(RoundedCornerShape(18.dp))
                .background(Color.White),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.widthIn(max = 120.dp)
                    .fillMaxHeight()
                    .clickable(onClick = onPickCity)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Label(draft.city, 16, Pine, true, Modifier.weight(1f, false), 1)
                Icon(Icons.Rounded.ExpandMore, "切换城市", Modifier.size(19.dp), Pine)
            }
            Box(Modifier.size(1.dp, 22.dp).background(Hairline))
            Row(
                Modifier.fillMaxHeight()
                    .weight(1f)
                    .clickable(onClick = onSearchPlace)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.Search, null, Modifier.size(20.dp), Gray)
                Label("搜景点、餐厅、咖啡馆…", 14, Gray, lines = 1)
            }
        }

        // Single clean horizontal hot-cities row
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HotCities.forEach { c ->
                val active = c == draft.city
                Box(
                    Modifier.clip(CircleShape)
                        .background(if (active) Pine else Color.White)
                        .border(1.dp, if (active) Pine else Hairline, CircleShape)
                        .clickable { if (!active) onChange(draft.copy(city = c)) }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Label(c, 13, if (active) Color.White else Ink, active)
                }
            }
            Box(
                Modifier.clip(CircleShape)
                    .background(Wash)
                    .clickable(onClick = onPickCity)
                    .padding(horizontal = 13.dp, vertical = 7.dp)
            ) {
                Label("更多 ›", 13, Pine, true)
            }
        }

        // Compact 4-in-1 quick source tiles
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            QuickTile(
                "收藏夹",
                Icons.Rounded.BookmarkBorder,
                badge = if (unaddedSavedInCity.isNotEmpty()) "${unaddedSavedInCity.size}" else "",
                modifier = Modifier.weight(1f),
                onClick = onPickSaved,
            )
            QuickTile("导攻略", Icons.Rounded.AddLink, modifier = Modifier.weight(1f), onClick = onImportGuide)
            QuickTile("分类选", Icons.Rounded.GridView, modifier = Modifier.weight(1f), onClick = onOpenHotSheet)
            QuickTile("自建点", Icons.Rounded.AddLocationAlt, modifier = Modifier.weight(1f), onClick = onOpenCustomSpot)
        }

        // Quiet 1-line AI Workshop shortcut banner (replaces the cramped 12-row AI card!)
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Mint.copy(.75f))
                .clickable(onClick = onOpenWorkshop)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(Pine),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(18.dp), Color.White)
            }
            Column(Modifier.weight(1f)) {
                Label("懒得慢慢选？直接告诉 AI 你的想法", 14, Pine, true)
                Label("支持多轮对话、追问澄清、自动填好全部三步", 12, Pine.copy(.72f))
            }
            Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp), Pine)
        }

        // Multi-city연游 toggle appears cleanly ONLY when multiple cities exist in draft
        if (draft.otherCities.isNotEmpty()) {
            SurfaceCard(padding = 14) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Label(
                            "周边跨城连游（${draft.city} + ${draft.otherCities.joinToString("、")}）",
                            13,
                            Pine,
                            true,
                        )
                        Label(
                            if (draft.settings.allowMultiCity) "已开启：按城市分天聚类并测算城际耗时"
                            else "未开启：仅规划${draft.city}，其余暂存",
                            12,
                            Gray,
                        )
                    }
                    Switch(
                        checked = draft.settings.allowMultiCity,
                        onCheckedChange = { enabled ->
                            onChange(draft.copy(settings = draft.settings.copy(allowMultiCity = enabled)))
                        },
                    )
                }
            }
        }

        // Either Selected List OR Editorial Visual Inspiration (clean focus, never both!)
        if (draft.active.isNotEmpty()) {
            SurfaceCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label("已选地点", 16, Ink, true, Modifier.weight(1f))
                    Label("${draft.active.size} 站", 13, Leaf, true)
                    if (draft.active.size >= 2) {
                        Spacer(Modifier.width(12.dp))
                        Label(
                            "清空",
                            13,
                            Gray,
                            modifier =
                                Modifier.clickable { onChange(draft.changeStops(emptyList())) }
                                    .padding(2.dp),
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    draft.active.forEachIndexed { idx, stop ->
                        if (idx > 0) HorizontalDivider(color = Hairline)
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Photo(
                                drawableForKey(stop.coverKey),
                                Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)),
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Label(stop.name, 15, Ink, true, Modifier.weight(1f, false), 1)
                                    Tag(
                                        if (stop.isMeal) "美食" else if (stop.isIndoor) "室内" else "景点",
                                        Wash,
                                        Pine,
                                    )
                                }
                                Label(
                                    stop.sourceExcerpt.ifBlank { stop.address.ifBlank { stop.city } },
                                    12,
                                    Gray,
                                    lines = 1,
                                )
                            }
                            IconButton(
                                onClick = {
                                    onChange(
                                        draft.changeStops(
                                            draft.active.filterIndexed { i, _ -> i != idx }
                                        )
                                    )
                                },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(Icons.Rounded.Close, "移除", Modifier.size(17.dp), Gray)
                            }
                        }
                    }
                }
                if (draft.active.size < draft.target) {
                    HorizontalDivider(color = Hairline)
                    SwitchRow("地点较少时，用同城推荐自动补足", draft.supplement) {
                        onChange(draft.copy(supplement = it))
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label("${draft.city}灵感 · 点一下加入", 16, Ink, true, Modifier.weight(1f))
                    if (loadingSuggestions) Label("更新中…", 12, Leaf)
                    else if (unaddedSavedInCity.isNotEmpty()) {
                        Label(
                            "导入 ${unaddedSavedInCity.size} 个收藏",
                            13,
                            Leaf,
                            true,
                            modifier =
                                Modifier.clickable {
                                        onChange(draft.changeStops(draft.active + unaddedSavedInCity))
                                    }
                                    .padding(4.dp),
                        )
                    }
                }
                if (suggestions.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        suggestions.take(8).forEach { stop ->
                            Box(
                                Modifier.size(152.dp, 118.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable { onChange(draft.changeStops(listOf(stop))) }
                            ) {
                                Photo(drawableForKey(stop.coverKey), Modifier.fillMaxSize())
                                Box(
                                    Modifier.fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(Color.Transparent, Color.Black.copy(.78f))
                                            )
                                        )
                                )
                                Box(
                                    Modifier.align(Alignment.TopEnd)
                                        .padding(8.dp)
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(.92f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Rounded.Add, "加入", Modifier.size(16.dp), Pine)
                                }
                                Column(
                                    Modifier.align(Alignment.BottomStart).padding(11.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Label(stop.name, 14, Color.White, true, lines = 1)
                                    Label(
                                        if (stop.isMeal) "本地美食" else if (stop.isIndoor) "室内好去处" else stop.city,
                                        11,
                                        Color.White.copy(.82f),
                                        lines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Step 2 of 3 — 出行日期、天数与起止锚点（Clean, progressive disclosure）
 */
@Composable
internal fun StepScheduleScreen(
    draft: TripDraft,
    bookingBusy: Boolean,
    bookingStatus: String,
    onScanBooking: () -> Unit,
    onPickHotel: (Int?) -> Unit,
    onChange: (TripDraft) -> Unit,
) {
    val context = LocalContext.current
    val time = draft.settings.departure
    var expandTiming by rememberSaveable {
        mutableStateOf(
            draft.settings.firstDayStartTime != null || draft.settings.lastDayEndTime != null
        )
    }
    var expandDayHotels by rememberSaveable { mutableStateOf(draft.settings.dayHotels.isNotEmpty()) }
    var showRangeCalendar by remember { mutableStateOf(false) }

    fun pickExactTime(initial: String, fallbackH: Int, fallbackM: Int, onPicked: (String) -> Unit) {
        val parts = initial.split(":")
        val h = parts.getOrNull(0)?.toIntOrNull() ?: fallbackH
        val m = parts.getOrNull(1)?.toIntOrNull() ?: fallbackM
        TimePickerDialog(
                context,
                { _, hh, mm -> onPicked("%02d:%02d".format(java.util.Locale.US, hh, mm)) },
                h,
                m,
                true,
            )
            .show()
    }

    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        StepHeadline("什么时候出发？", "系统会按真实星期避开博物馆闭馆日，按到达时刻排首末日")

        // Hero Date & Days Card
        SurfaceCard(padding = 20) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(
                    Modifier.weight(1f).clickable { showRangeCalendar = true },
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Label("出发日期", 12, Gray)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Label(tripDate(time, "M月d日 E"), 21, Ink, true)
                        Icon(Icons.Rounded.ExpandMore, "改日期", Modifier.size(22.dp), Pine)
                    }
                    Label(
                        if (draft.days == 1) "当天往返"
                        else "${tripDate(time, "M月d日 E", draft.days - 1)} 返程",
                        12,
                        Leaf,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        enabled = draft.days > 1,
                        onClick = { onChange(draft.copy(days = draft.days - 1)) },
                        modifier = Modifier.size(40.dp).background(Wash, CircleShape),
                    ) {
                        Icon(Icons.Rounded.Remove, "减一天")
                    }
                    Column(
                        Modifier.widthIn(min = 54.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Label("${draft.days}", 20, Pine, true)
                        Label("天", 11, Gray)
                    }
                    IconButton(
                        enabled = draft.days < 10,
                        onClick = { onChange(draft.copy(days = draft.days + 1)) },
                        modifier = Modifier.size(40.dp).background(Wash, CircleShape),
                    ) {
                        Icon(Icons.Rounded.Add, "加一天")
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(1, 2, 3, 4, 5, 6, 7).forEach { d ->
                    val active = draft.days == d
                    Box(
                        Modifier.weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) Pine else Wash)
                            .clickable { onChange(draft.copy(days = d)) }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Label("${d}天", 13, if (active) Color.White else Ink, active)
                    }
                }
            }
        }

        // Clean single-row Booking OCR shortcut
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Mint.copy(.7f))
                .clickable(enabled = !bookingBusy, onClick = onScanBooking)
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(38.dp).clip(CircleShape).background(Color.White),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.AutoMirrored.Rounded.ReceiptLong, null, Modifier.size(20.dp), Pine)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Label(
                    if (bookingBusy) "正在端侧 OCR 识别订单…" else "导入机票 / 高铁 / 酒店截图",
                    14,
                    Pine,
                    true,
                )
                Label(
                    bookingStatus.ifBlank { "自动识别日期、精确落地返程时刻与酒店" },
                    12,
                    if (bookingStatus.startsWith("未") || bookingStatus.startsWith("识别失败")) Red
                    else Pine.copy(.72f),
                    lines = 2,
                )
            }
            if (!bookingBusy) Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp), Pine)
        }

        // Progressive disclosure: Arrival & Departure timing (compact summary -> expands cleanly)
        val arrSummary =
            draft.settings.firstDayStartExact.ifBlank {
                arrivalSlots.firstOrNull { it.first == draft.settings.arrivalSlot }?.second ?: "上午到"
            }
        val depSummary =
            draft.settings.lastDayEndExact.ifBlank {
                departureSlots.firstOrNull { it.first == draft.settings.departureSlot }?.second ?: "晚上走"
            }
        SurfaceCard(padding = 16) {
            Row(
                Modifier.fillMaxWidth().clickable { expandTiming = !expandTiming },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Rounded.Schedule, null, Modifier.size(20.dp), Pine)
                Column(Modifier.weight(1f)) {
                    Label("到达与返程时刻", 15, Ink, true)
                    Label("首日 $arrSummary · 末日 $depSummary", 12, Leaf)
                }
                Icon(
                    if (expandTiming) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    null,
                    Modifier.size(22.dp),
                    Gray,
                )
            }
            AnimatedVisibility(visible = expandTiming) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    HorizontalDivider(color = Hairline)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Label("首日到达", 13, Ink, true, Modifier.weight(1f))
                            Label(
                                if (draft.settings.firstDayStartExact.isNotBlank())
                                    "精确 ${draft.settings.firstDayStartExact} ✎"
                                else "选精确分钟 ›",
                                12,
                                Leaf,
                                true,
                                modifier =
                                    Modifier.clickable {
                                            pickExactTime(draft.settings.firstDayStartExact, 14, 0) { picked ->
                                                onChange(
                                                    draft.copy(
                                                        settings =
                                                            draft.settings.copy(firstDayStartExact = picked)
                                                    )
                                                )
                                            }
                                        }
                                        .padding(4.dp),
                            )
                        }
                        TripSegments(
                            arrivalSlots.map { it.second },
                            arrivalSlots.indexOfFirst { it.first == draft.settings.arrivalSlot }.coerceAtLeast(0),
                        ) { idx ->
                            onChange(
                                draft.copy(
                                    settings =
                                        draft.settings.copy(
                                            arrivalSlot = arrivalSlots[idx].first,
                                            firstDayStartExact = "",
                                        )
                                )
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Label("末日返程", 13, Ink, true, Modifier.weight(1f))
                            Label(
                                if (draft.settings.lastDayEndExact.isNotBlank())
                                    "精确 ${draft.settings.lastDayEndExact} ✎"
                                else "选精确分钟 ›",
                                12,
                                Leaf,
                                true,
                                modifier =
                                    Modifier.clickable {
                                            pickExactTime(draft.settings.lastDayEndExact, 17, 30) { picked ->
                                                onChange(
                                                    draft.copy(
                                                        settings =
                                                            draft.settings.copy(lastDayEndExact = picked)
                                                    )
                                                )
                                            }
                                        }
                                        .padding(4.dp),
                            )
                        }
                        TripSegments(
                            departureSlots.map { it.second },
                            departureSlots.indexOfFirst { it.first == draft.settings.departureSlot }.coerceAtLeast(2),
                        ) { idx ->
                            onChange(
                                draft.copy(
                                    settings =
                                        draft.settings.copy(
                                            departureSlot = departureSlots[idx].first,
                                            lastDayEndExact = "",
                                        )
                                )
                            )
                        }
                    }
                }
            }
        }

        // Hotel Anchor Card (clean single row + optional per-day switcher)
        val hotel = draft.settings.hotelAnchor
        SurfaceCard(padding = 16) {
            Row(
                Modifier.fillMaxWidth().clickable { onPickHotel(null) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Rounded.Hotel, null, Modifier.size(20.dp), Pine)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Label("入住酒店 / 出发锚点", 15, Ink, true)
                    Label(
                        hotel?.name ?: "选填 · 设置后每天首末站就近少折返",
                        12,
                        if (hotel != null) Leaf else Gray,
                        lines = 1,
                    )
                }
                if (hotel != null) {
                    IconButton(
                        onClick = { onChange(draft.copy(settings = draft.settings.copy(hotelAnchor = null))) },
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(Icons.Rounded.Close, "清除", Modifier.size(16.dp), Gray)
                    }
                } else {
                    Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp), Gray)
                }
            }
            if (draft.days >= 2) {
                HorizontalDivider(color = Hairline)
                Row(
                    Modifier.fillMaxWidth().clickable { expandDayHotels = !expandDayHotels },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Label(
                        if (draft.settings.dayHotels.isNotEmpty())
                            "按天换酒店（已指定 ${draft.settings.dayHotels.size} 天）"
                        else "需要按天换住不同酒店？",
                        13,
                        Pine,
                        true,
                        Modifier.weight(1f),
                    )
                    Icon(
                        if (expandDayHotels) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        null,
                        Modifier.size(20.dp),
                        Gray,
                    )
                }
                AnimatedVisibility(visible = expandDayHotels) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        (1..draft.days).forEach { dNum ->
                            val dh = draft.settings.dayHotels[dNum]
                            Row(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Wash)
                                    .clickable { onPickHotel(dNum) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Tag("D$dNum", if (dh != null) Mint else Color.White, Pine)
                                Label(
                                    dh?.name ?: (hotel?.name?.let { "沿用：$it" } ?: "指定第 $dNum 天酒店"),
                                    13,
                                    if (dh != null) Pine else Gray,
                                    dh != null,
                                    Modifier.weight(1f),
                                    1,
                                )
                                if (dh != null) {
                                    Label(
                                        "清除",
                                        12,
                                        Red,
                                        modifier =
                                            Modifier.clickable {
                                                    onChange(
                                                        draft.copy(
                                                            settings =
                                                                draft.settings.copy(
                                                                    dayHotels = draft.settings.dayHotels - dNum
                                                                )
                                                        )
                                                    )
                                                }
                                                .padding(4.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRangeCalendar) {
        DateRangeCalendarSheet(
            initialStartMs = time,
            initialDays = draft.days,
            onDismiss = { showRangeCalendar = false },
            onConfirm = { startMs, pickedDays ->
                onChange(
                    draft.copy(
                        days = pickedDays,
                        settings = draft.settings.copy(departure = startMs),
                    )
                )
            },
        )
    }
}

/**
 * Step 3 of 3 — 节奏与显式约束（Clean, editorial taste selector）
 */
@Composable
internal fun StepPreferenceScreen(
    settings: TripSettings,
    onReset: () -> Unit,
    onChange: (TripSettings) -> Unit,
) {
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                StepHeadline("希望怎么玩？", "每一项都会直接进入求解器，影响路线与体检")
            }
            Label(
                "重置",
                13,
                Leaf,
                true,
                modifier = Modifier.clickable(onClick = onReset).padding(bottom = 8.dp, start = 8.dp),
            )
        }

        // 1. Pace — clean 3 visual cards
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Label("每日节奏", 15, Ink, true)
            val paceSubs = listOf("约 2 站 · 慢逛", "约 3 站 · 均衡", "约 4 站 · 高效")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                paceNames.forEachIndexed { idx, name ->
                    val active = settings.pace == idx
                    Column(
                        Modifier.weight(1f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (active) Pine else Color.White)
                            .border(1.dp, if (active) Pine else Hairline, RoundedCornerShape(18.dp))
                            .clickable { onChange(settings.copy(pace = idx)) }
                            .padding(vertical = 15.dp, horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Label(name, 16, if (active) Color.White else Ink, true)
                        Label(paceSubs[idx], 11, if (active) Color.White.copy(.78f) else Gray, lines = 1)
                    }
                }
            }
        }

        // 2. Companion, Budget, Transport — unified clean card with calm dividers
        SurfaceCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label("同行人群", 14, Ink, true, Modifier.weight(1f))
                    if (settings.companionType == "parents") Label("自动轻体力模式", 12, Leaf, true)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    companionOptions.forEach { (key, label) ->
                        val active = settings.companionType == key
                        Box(
                            Modifier.weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) Mint else Wash)
                                .clickable { onChange(settings.copy(companionType = key)) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Label(label, 12, if (active) Pine else Ink, active, lines = 1)
                        }
                    }
                }
            }

            HorizontalDivider(color = Hairline)

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Label("主要交通", 14, Ink, true)
                TripSegments(
                    transportNames,
                    transportKeys.indexOf(settings.mode).coerceAtLeast(0),
                ) { onChange(settings.copy(mode = transportKeys[it])) }
            }

            HorizontalDivider(color = Hairline)

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Label("每日人均预算上限", 14, Ink, true)
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    budgetOptions.forEach { (amount, label) ->
                        val active = settings.dailyBudgetCny == amount
                        Box(
                            Modifier.weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) Mint else Wash)
                                .clickable { onChange(settings.copy(dailyBudgetCny = amount)) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Label(label, 11, if (active) Pine else Ink, active, lines = 1)
                        }
                    }
                }
            }
        }

        // 3. Travel Theme — clean 2x3 pills
        SurfaceCard {
            Label("旅行兴趣", 14, Ink, true)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                tripThemes.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { theme ->
                            val active = theme == settings.theme
                            Box(
                                Modifier.weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (active) Mint else Wash)
                                    .clickable { onChange(settings.copy(theme = theme)) }
                                    .padding(vertical = 11.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Label(theme, 13, if (active) Pine else Ink, active)
                            }
                        }
                    }
                }
            }
        }

        // 4. Hard Avoidance Switches
        SurfaceCard(padding = 14) {
            SwitchRow("晚点出门 · 10:30 后出发", settings.lateStart) {
                onChange(settings.copy(lateStart = it))
            }
            HorizontalDivider(color = Hairline)
            SwitchRow("避开排队超过 20 分钟的地点", settings.avoidQueues) {
                onChange(settings.copy(avoidQueues = it))
            }
        }
    }
}
