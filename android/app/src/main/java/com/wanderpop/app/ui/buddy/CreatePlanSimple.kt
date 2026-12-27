package com.wanderpop.app.ui.buddy

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val QuickCities = listOf("西安", "厦门", "成都", "大理", "杭州", "重庆", "北京", "上海", "青岛", "南京", "长沙", "广州")

/**
 * 极简渐进式创建行程页（对标圆周旅迹图 2 → 图 3 → 图 4）：
 * - 未选目的地：只问一个问题「你想去哪里？」+ 搜索框 + 热门城市胶囊
 * - 选定目的地后：平滑展开 3 个核心问题（去哪里 / 去多久 / 选择想去的地点 → 一键打开热门地点推荐多选）
 * - 进阶偏好（日期细节、订单识别、酒店锚点、交通与节奏）收进轻量底部抽屉，不打扰主流程
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProgressiveCreatePlanScreen(
    draft: TripDraft,
    cityConfirmed: Boolean,
    savedCountInCity: Int,
    onSelectCity: (String) -> Unit,
    onClearCity: () -> Unit,
    onOpenDateSheet: () -> Unit,
    onOpenHotSpots: () -> Unit,
    onOpenSearchPlace: () -> Unit,
    onOpenSaved: () -> Unit,
    onOpenImportGuide: () -> Unit,
    onOpenPreferenceSheet: () -> Unit,
    onOpenCustomSpot: () -> Unit,
    onOpenAiWorkshop: () -> Unit,
    onRemoveStop: (PlanStop) -> Unit,
    onClearStops: () -> Unit,
) {
    var cityInput by remember { mutableStateOf("") }
    val filteredCities =
        remember(cityInput) {
            val q = cityInput.trim().cityName()
            if (q.isEmpty()) QuickCities
            else QuickCities.filter { it.contains(q) }
        }
    val startLabel = tripDate(draft.settings.departure, "MM.dd")
    val endMs = draft.settings.departure + (draft.days - 1).coerceAtLeast(0) * 86_400_000L
    val endLabel = tripDate(endMs, "MM.dd")
    val modeLabel = transportLabelFor(draft.settings.mode)
    val paceLabel = listOf("轻松", "适中", "紧凑").getOrElse(draft.settings.pace) { "适中" }

    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        // 1. 你想去哪里？
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "你想去哪里？",
                color = Ink,
                fontSize = 25.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
            )

            if (!cityConfirmed) {
                // Step A: Ultra-clean single-focus destination input (exact Screenshot 2!)
                OutlinedTextField(
                    value = cityInput,
                    onValueChange = { cityInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Pine) },
                    trailingIcon = {
                        if (cityInput.trim().isNotEmpty()) {
                            TextButton(
                                onClick = {
                                    val chosen = cityInput.trim().cityName()
                                    if (chosen.isNotEmpty()) {
                                        onSelectCity(chosen)
                                        cityInput = ""
                                    }
                                }
                            ) {
                                Text("确定", color = Pine, fontWeight = FontWeight.Bold)
                            }
                        }
                    },
                    placeholder = { Text("输入目的地城市，或点下方热门城市", color = Gray, fontSize = 14.sp) },
                    shape = RoundedCornerShape(22.dp),
                    singleLine = true,
                    colors =
                        OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color.White,
                            unfocusedContainerColor = Color.White,
                            focusedBorderColor = Pine,
                            unfocusedBorderColor = Hairline,
                        ),
                )

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Label("热门目的地", 13, Gray, true)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        filteredCities.forEach { c ->
                            Box(
                                Modifier.clip(CircleShape)
                                    .background(Color.White)
                                    .border(1.dp, Hairline, CircleShape)
                                    .clickable {
                                        onSelectCity(c)
                                        cityInput = ""
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                Label(c, 14, Ink, true)
                            }
                        }
                        val typedCity = cityInput.trim().cityName()
                        if (typedCity.isNotEmpty() && typedCity !in filteredCities) {
                            Box(
                                Modifier.clip(CircleShape)
                                    .background(Mint)
                                    .clickable {
                                        onSelectCity(typedCity)
                                        cityInput = ""
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                Label("去「$typedCity」→", 14, Pine, true)
                            }
                        }
                    }
                }

                // Gentle AI shortcut right on screen 1
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White)
                        .border(1.dp, Hairline, RoundedCornerShape(18.dp))
                        .clickable(onClick = onOpenAiWorkshop)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        Modifier.size(34.dp).clip(CircleShape).background(Mint),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(18.dp), Pine)
                    }
                    Column(Modifier.weight(1f)) {
                        Label("还没想好？直接告诉 AI 你的想法", 14, Ink, true)
                        Label("例如：周末去厦门看海吃小吃，别太累", 12, Gray)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), Gray)
                }
            } else {
                // Step B: Compact selected city card (exact Screenshot 3!)
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White)
                        .border(1.dp, Hairline, RoundedCornerShape(20.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            Modifier.clip(CircleShape)
                                .background(Wash)
                                .clickable(onClick = onClearCity)
                                .padding(horizontal = 13.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Label("${draft.city}市", 14, Ink, true)
                            Icon(Icons.Rounded.Close, "更换目的地", Modifier.size(15.dp), Gray)
                        }
                        if (draft.settings.allowMultiCity) {
                            Tag("跨城模式", Mint, Pine)
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onClearCity)
                            .padding(vertical = 4.dp, horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.Search, null, Modifier.size(19.dp), Gray)
                        Label("点击更换目的地城市", 14, Gray)
                    }
                }
            }
        }

        // 2 & 3. Smoothly revealed once destination is picked (exact Screenshot 3!)
        AnimatedVisibility(visible = cityConfirmed) {
            Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
                // 2. 你想去多久？
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "你想去多久？",
                        color = Ink,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color.White)
                            .border(1.dp, Hairline, RoundedCornerShape(20.dp))
                            .clickable(onClick = onOpenDateSheet)
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Rounded.DateRange, null, Modifier.size(20.dp), Pine)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Label(
                                "$startLabel 至 $endLabel · ${draft.days}天${(draft.days - 1).coerceAtLeast(0)}晚",
                                15,
                                Ink,
                                true,
                            )
                            val anchorHint =
                                draft.settings.hotelAnchor?.name?.let { "住：$it" }
                                    ?: "点击调整日期、天数或识别机酒订单"
                            Label(anchorHint, 12, Gray, lines = 1)
                        }
                        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), Gray)
                    }
                }

                // 3. 选择想去的地点
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "选择想去的地点",
                            color = Ink,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        if (draft.active.isNotEmpty()) {
                            TextButton(onClick = onClearStops) {
                                Text("清空 (${draft.active.size})", color = Gray, fontSize = 12.sp)
                            }
                        }
                    }

                    // Primary 1-tap Hot Spots Recommendation entry (exact Screenshot 3 → Screenshot 4!)
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color.White)
                            .border(1.dp, Hairline, RoundedCornerShape(20.dp))
                            .clickable(onClick = onOpenHotSpots)
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Rounded.AddLocationAlt, null, Modifier.size(20.dp), Pine)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Label(
                                if (draft.active.isEmpty()) "${draft.city}热门地点推荐"
                                else "继续从${draft.city}热门推荐挑选",
                                15,
                                Ink,
                                true,
                            )
                            Label(
                                if (draft.active.isEmpty()) "一键勾选必去景点、美食街与室内馆，也可留空自动排"
                                else "已选 ${draft.active.size} 个地点 · 支持全选与分类筛选",
                                12,
                                Gray,
                            )
                        }
                        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), Gray)
                    }

                    // Selected stops chips
                    if (draft.active.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            draft.active.forEach { stop ->
                                Row(
                                    Modifier.clip(CircleShape)
                                        .background(Mint)
                                        .clickable { onRemoveStop(stop) }
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Label(stop.name, 13, Pine, true, lines = 1)
                                    Icon(Icons.Rounded.Close, "移除", Modifier.size(14.dp), Pine)
                                }
                            }
                        }
                    }

                    // Quiet secondary utility strip (search / saved / guide / custom / preferences)
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SubtleUtilityPill("搜${draft.city}地点", Icons.Rounded.Search, onOpenSearchPlace)
                        SubtleUtilityPill(
                            if (savedCountInCity > 0) "收藏夹($savedCountInCity)" else "收藏夹",
                            Icons.Rounded.BookmarkBorder,
                            onOpenSaved,
                        )
                        SubtleUtilityPill("导入攻略", Icons.Rounded.Description, onOpenImportGuide)
                        SubtleUtilityPill("自定义打点", Icons.Rounded.EditLocationAlt, onOpenCustomSpot)
                        SubtleUtilityPill("偏好 · $modeLabel/$paceLabel", Icons.Rounded.Tune, onOpenPreferenceSheet)
                    }
                }
            }
        }
    }
}

@Composable
private fun SubtleUtilityPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    Row(
        Modifier.clip(CircleShape)
            .background(Color.White)
            .border(1.dp, Hairline, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(icon, null, Modifier.size(15.dp), Pine)
        Label(label, 12, Ink, true, lines = 1)
    }
}
