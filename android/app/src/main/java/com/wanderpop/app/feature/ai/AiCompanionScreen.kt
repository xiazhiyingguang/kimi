package com.wanderpop.app.feature.ai

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Luggage
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wanderpop.app.data.model.AiCard
import com.wanderpop.app.data.model.AiChatMessage
import com.wanderpop.app.data.model.AiSuggestedPoi
import com.wanderpop.app.data.model.EventType
import com.wanderpop.app.data.model.SampleStop
import com.wanderpop.app.data.repo.WanderPopRepository
import com.wanderpop.app.ui.components.SoftCard
import com.wanderpop.app.ui.components.SoftInputField
import com.wanderpop.app.ui.components.SoftPillButton
import com.wanderpop.app.ui.components.TonalBadge
import com.wanderpop.app.ui.components.WanderIcons
import com.wanderpop.app.ui.components.visualStyle
import com.wanderpop.app.ui.theme.CanvasPorcelain
import com.wanderpop.app.ui.theme.CoralPrimary
import com.wanderpop.app.ui.theme.CoralSoft
import com.wanderpop.app.ui.theme.HairlineBorder
import com.wanderpop.app.ui.theme.InkPrimary
import com.wanderpop.app.ui.theme.InkSecondary
import com.wanderpop.app.ui.theme.InkTertiary
import com.wanderpop.app.ui.theme.MintAccent
import com.wanderpop.app.ui.theme.MintSoft
import com.wanderpop.app.ui.theme.SurfaceSubtle
import com.wanderpop.app.ui.theme.SurfaceWhite
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * WanderPop 原创旅行 AI 搭子界面：
 * - 所有大模型调用均通过后端安全代理（DeepSeek 密钥仅存于后端，前端零暴露）
 * - 支持实时流式回复、结构化打卡地点一键入房、游记文本 AI 抽取建行程
 */
@Composable
fun AiCompanionScreen(
    repo: WanderPopRepository,
    onOpenTrip: (String) -> Unit
) {
    val profile by repo.userProfile.collectAsState()
    val trips by repo.tripsFlow.collectAsState(initial = emptyList())
    val addedPlaceKeys by repo.aiAddedPlaceIdsFlow.collectAsState(initial = emptySet())
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    val messages = remember { mutableStateListOf<AiChatMessage>() }
    var input by remember { mutableStateOf("") }
    var selectedTripId by remember { mutableStateOf<String?>(null) }
    var showTripPickerMenu by remember { mutableStateOf(false) }
    var showParseDialog by remember { mutableStateOf(false) }
    var feedbackBanner by remember { mutableStateOf<String?>(null) }

    val activeTrip = trips.firstOrNull { it.id == selectedTripId } ?: trips.firstOrNull()
    val activeTripId = activeTrip?.id ?: "trip_dali_demo"

    LaunchedEffect(feedbackBanner) {
        if (feedbackBanner != null) {
            delay(2500)
            feedbackBanner = null
        }
    }

    fun sendUserPrompt(prompt: String) {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty()) return
        focusManager.clearFocus()
        keyboardController?.hide()

        messages.add(AiChatMessage(id = "u_${UUID.randomUUID().toString().take(6)}", isUser = true, userText = trimmed))
        val aiMsgId = "a_${UUID.randomUUID().toString().take(6)}"
        messages.add(
            AiChatMessage(
                id = aiMsgId,
                isUser = false,
                cards = listOf(AiCard.Thinking("正在思考出行方案…", isExpanded = true)),
                isStreaming = true
            )
        )

        scope.launch {
            listState.animateScrollToItem(messages.lastIndex)

            var thinkingSummary = "已结合地理距离与游玩节奏为你排好顺路动线。"
            val markdownBuf = StringBuilder()
            var poiCard: AiCard.PoiList? = null
            var journeyCard: AiCard.JourneyPlan? = null

            fun rebuildMessage(streaming: Boolean) {
                val idx = messages.indexOfFirst { it.id == aiMsgId }
                if (idx < 0) return
                val cardList = buildList<AiCard> {
                    add(AiCard.Thinking(thinkingSummary, isExpanded = streaming && markdownBuf.isEmpty()))
                    if (markdownBuf.isNotEmpty()) {
                        add(AiCard.Markdown(markdownBuf.toString()))
                    }
                    poiCard?.let { add(it) }
                    journeyCard?.let { add(it) }
                }
                messages[idx] = messages[idx].copy(cards = cardList, isStreaming = streaming)
            }

            val remoteRes = repo.streamAiChatViaBackend(
                prompt = trimmed,
                tripId = activeTripId,
                onThinking = { summary ->
                    thinkingSummary = summary
                    rebuildMessage(streaming = true)
                },
                onDelta = { delta ->
                    markdownBuf.append(delta)
                    rebuildMessage(streaming = true)
                },
                onPoiList = { remoteMsgId, city, pois ->
                    poiCard = AiCard.PoiList(messageId = remoteMsgId.ifBlank { aiMsgId }, city = city, pois = pois)
                    rebuildMessage(streaming = true)
                },
                onJourneyPlan = { title, city, daysCount, styleTag, stops ->
                    journeyCard = AiCard.JourneyPlan(title, city, daysCount, styleTag, stops)
                    rebuildMessage(streaming = true)
                },
                onDone = {
                    rebuildMessage(streaming = false)
                }
            )

            // 若后端暂不可达则无缝降级本地离线助手，保证永不报错卡死
            if (remoteRes.isFailure && markdownBuf.isEmpty()) {
                val plan = buildUniversalLocalPlan(trimmed)
                val stops = plan.pois.mapIndexed { i, p ->
                    SampleStop(
                        dayIndex = ((i / 2) + 1).coerceAtMost(plan.daysCount),
                        title = p.name,
                        eventType = p.eventType,
                        lat = p.lat,
                        lng = p.lng,
                        startTime = "${10 + (i % 2) * 5}:00",
                        note = p.highlight
                    )
                }
                for (chunk in plan.markdown.chunked(10)) {
                    delay(22)
                    markdownBuf.append(chunk)
                    rebuildMessage(streaming = true)
                }
                if (plan.pois.isNotEmpty()) {
                    poiCard = AiCard.PoiList(messageId = aiMsgId, city = plan.city, pois = plan.pois)
                    journeyCard = AiCard.JourneyPlan("${plan.city} · AI 定制路线", plan.city, plan.daysCount, "轻松漫游", stops)
                }
                rebuildMessage(streaming = false)
            } else {
                rebuildMessage(streaming = false)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SurfaceWhite)
            .statusBarsPadding()
    ) {
        // 1. 极简两元素顶栏：目标行程选择 + 新对话
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(modifier = Modifier.weight(1f)) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = SurfaceSubtle,
                    modifier = Modifier.clickable { showTripPickerMenu = true }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Luggage, contentDescription = null, tint = CoralPrimary, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "导入至：${activeTrip?.title ?: "选择行程"}",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, tint = InkSecondary, modifier = Modifier.size(18.dp))
                    }
                }

                DropdownMenu(
                    expanded = showTripPickerMenu,
                    onDismissRequest = { showTripPickerMenu = false },
                    modifier = Modifier.background(SurfaceWhite)
                ) {
                    trips.forEach { t ->
                        DropdownMenuItem(
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.Luggage,
                                    contentDescription = null,
                                    tint = if (t.id == activeTripId) CoralPrimary else InkSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            text = {
                                Text(
                                    text = "${t.title} (${t.cityName})",
                                    fontSize = 13.sp,
                                    fontWeight = if (t.id == activeTripId) FontWeight.Bold else FontWeight.Normal,
                                    color = if (t.id == activeTripId) CoralPrimary else InkPrimary
                                )
                            },
                            onClick = {
                                selectedTripId = t.id
                                showTripPickerMenu = false
                                feedbackBanner = "已切换导入目标为「${t.title}」"
                            }
                        )
                    }
                }
            }

            Spacer(Modifier.width(10.dp))

            Surface(shape = CircleShape, color = SurfaceSubtle) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clickable {
                            messages.clear()
                            feedbackBanner = "已开启新对话"
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.EditNote, contentDescription = "新对话", tint = InkPrimary, modifier = Modifier.size(19.dp))
                }
            }
        }

        if (feedbackBanner != null) {
            Surface(
                modifier = Modifier
                    .padding(horizontal = 18.dp, vertical = 4.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MintSoft
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(feedbackBanner!!, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = MintAccent)
                    if (activeTrip != null && feedbackBanner!!.contains("已加入")) {
                        Text(
                            text = "去查看",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MintAccent,
                            modifier = Modifier.clickable { onOpenTrip(activeTrip.id) }
                        )
                    }
                }
            }
        }

        // 2. 主区：居中原创旅行纸飞机徽章 + 清爽对话流
        if (messages.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = {
                            focusManager.clearFocus()
                            keyboardController?.hide()
                        })
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 32.dp)
                ) {
                    WanderIcons.WanderAiEmblem(modifier = Modifier.size(62.dp))
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = "${profile.nickname}，下一站\n想去哪里出发？",
                        fontSize = 21.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = InkPrimary,
                        lineHeight = 30.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "告诉我目的地、天数或同行人数，帮你串联顺路小店与行程",
                        fontSize = 12.5.sp,
                        color = InkTertiary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = {
                            focusManager.clearFocus()
                            keyboardController?.hide()
                        })
                    },
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    if (msg.isUser) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Surface(
                                shape = RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp),
                                color = CoralSoft
                            ) {
                                Text(
                                    text = msg.userText,
                                    color = InkPrimary,
                                    fontSize = 14.5.sp,
                                    lineHeight = 21.sp,
                                    modifier = Modifier.padding(horizontal = 15.dp, vertical = 10.dp)
                                )
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            msg.cards.forEachIndexed { cardIdx, card ->
                                when (card) {
                                    is AiCard.Thinking -> {
                                        var expanded by remember(msg.id, cardIdx) { mutableStateOf(card.isExpanded) }
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(CanvasPorcelain)
                                                .clickable { expanded = !expanded }
                                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = CoralPrimary, modifier = Modifier.size(14.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("规划思路", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = InkSecondary, modifier = Modifier.weight(1f))
                                                Icon(
                                                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                                    contentDescription = null,
                                                    tint = InkTertiary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                            if (expanded) {
                                                Spacer(Modifier.height(5.dp))
                                                Text(card.summary, fontSize = 12.sp, color = InkSecondary, lineHeight = 18.sp)
                                            }
                                        }
                                    }

                                    is AiCard.Markdown -> {
                                        Text(
                                            text = card.text,
                                            fontSize = 15.sp,
                                            color = InkPrimary,
                                            lineHeight = 23.sp,
                                            modifier = Modifier.padding(horizontal = 2.dp)
                                        )
                                    }

                                    is AiCard.Choices -> Unit

                                    is AiCard.PoiList -> {
                                        SoftCard(
                                            modifier = Modifier.fillMaxWidth(),
                                            backgroundColor = CanvasPorcelain,
                                            cornerRadius = 18.dp,
                                            elevation = 0.dp
                                        ) {
                                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                Text("${card.city} 推荐打卡点", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                                                card.pois.forEach { poi ->
                                                    val isAdded = "${card.messageId}:${poi.poiId}" in addedPlaceKeys
                                                    val (icon, tintBg, tintFg) = poi.eventType.visualStyle()
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(RoundedCornerShape(14.dp))
                                                            .background(SurfaceWhite)
                                                            .padding(10.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(34.dp)
                                                                .clip(RoundedCornerShape(10.dp))
                                                                .background(tintBg),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            Icon(icon, contentDescription = null, tint = tintFg, modifier = Modifier.size(17.dp))
                                                        }
                                                        Spacer(Modifier.width(10.dp))
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(poi.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
                                                            Text(poi.highlight, fontSize = 11.sp, color = InkSecondary)
                                                        }
                                                        Spacer(Modifier.width(8.dp))
                                                        TonalBadge(
                                                            text = if (isAdded) "已加入" else "加入",
                                                            backgroundColor = if (isAdded) MintSoft else CoralSoft,
                                                            textColor = if (isAdded) MintAccent else CoralPrimary,
                                                            icon = if (isAdded) Icons.Rounded.Check else Icons.Rounded.Add,
                                                            modifier = Modifier.clickable {
                                                                if (!isAdded) {
                                                                    scope.launch {
                                                                        repo.addAiPoiToTrip(
                                                                            tripId = activeTripId,
                                                                            messageId = card.messageId,
                                                                            poiId = poi.poiId,
                                                                            name = poi.name,
                                                                            type = poi.eventType,
                                                                            lat = poi.lat,
                                                                            lng = poi.lng,
                                                                            note = poi.highlight
                                                                        )
                                                                        feedbackBanner = "已加入「${poi.name}」到 ${activeTrip?.title ?: "行程"}"
                                                                    }
                                                                }
                                                            }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    is AiCard.JourneyPlan -> {
                                        SoftCard(
                                            modifier = Modifier.fillMaxWidth(),
                                            cornerRadius = 18.dp,
                                            elevation = 2.dp,
                                            backgroundColor = SurfaceWhite
                                        ) {
                                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(Icons.Rounded.Map, contentDescription = null, tint = CoralPrimary, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("${card.title} · ${card.daysCount} 天", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                                                }
                                                card.stops.forEach { s ->
                                                    Text("Day ${s.dayIndex}  ${s.startTime}  ·  ${s.title}", fontSize = 12.sp, color = InkSecondary)
                                                }
                                                Spacer(Modifier.height(2.dp))
                                                SoftPillButton(
                                                    text = "一键保存为多人行程房",
                                                    containerColor = CoralPrimary,
                                                    height = 38.dp,
                                                    onClick = {
                                                        scope.launch {
                                                            val newId = repo.createTripFromPlan(
                                                                title = card.title,
                                                                city = card.city,
                                                                daysCount = card.daysCount,
                                                                styleTag = card.styleTag,
                                                                stops = card.stops
                                                            )
                                                            onOpenTrip(newId)
                                                        }
                                                    },
                                                    modifier = Modifier.fillMaxWidth()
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
        }

        // 3. 通用旅行快捷能力条
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 10.dp)
        ) {
            item {
                QuickSkillPill(Icons.Rounded.Link, "解析游记") { showParseDialog = true }
            }
            item {
                QuickSkillPill(Icons.Rounded.Route, "智能排路线") {
                    input = "帮我规划 3 天轻松顺路的旅行路线，目的地是："
                }
            }
            item {
                QuickSkillPill(Icons.Rounded.Restaurant, "找地道美食") {
                    input = "推荐口碑最好的本地美食与宝藏小店，目的地是："
                }
            }
            item {
                QuickSkillPill(Icons.Rounded.Checklist, "预算与清单") {
                    sendUserPrompt("帮我整理一份多人出行的通用预算分摊建议和必备行李清单")
                }
            }
        }

        // 4. 悬浮圆角输入胶囊
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 10.dp),
            shape = RoundedCornerShape(999.dp),
            color = SurfaceWhite,
            shadowElevation = 6.dp,
            border = BorderStroke(0.8.dp, HairlineBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = SurfaceSubtle,
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable { showParseDialog = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "解析游记", tint = InkPrimary, modifier = Modifier.size(20.dp))
                    }
                }

                Spacer(Modifier.width(10.dp))

                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (input.isEmpty()) {
                        Text("输入目的地、天数或想问的问题…", color = InkTertiary, fontSize = 14.5.sp)
                    }
                    BasicTextField(
                        value = input,
                        onValueChange = { input = it },
                        singleLine = true,
                        textStyle = TextStyle(color = InkPrimary, fontSize = 14.5.sp),
                        cursorBrush = SolidColor(CoralPrimary),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(Modifier.width(8.dp))

                Surface(
                    shape = CircleShape,
                    color = if (input.isNotBlank()) CoralPrimary else SurfaceSubtle
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clickable(enabled = input.isNotBlank()) {
                                val text = input
                                input = ""
                                sendUserPrompt(text)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowUpward,
                            contentDescription = "发送",
                            tint = if (input.isNotBlank()) SurfaceWhite else InkTertiary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }
    }

    if (showParseDialog) {
        var rawText by remember { mutableStateOf("") }
        var parsing by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { if (!parsing) showParseDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("游记文本解析转行程", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = InkPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("粘贴任意游记正文或攻略片段，AI 自动识别地点并生成多人行程房：", fontSize = 12.sp, color = InkSecondary)
                    SoftInputField(
                        value = rawText,
                        onValueChange = { rawText = it },
                        placeholder = "粘贴小红书、马蜂窝或朋友圈攻略内容…",
                        singleLine = false,
                        minLines = 4
                    )
                }
            },
            confirmButton = {
                SoftPillButton(
                    text = if (parsing) "AI 解析中…" else "抽取并建房",
                    height = 38.dp,
                    enabled = rawText.isNotBlank() && !parsing,
                    onClick = {
                        parsing = true
                        scope.launch {
                            val remote = repo.parseTravelNoteViaBackend(rawText)
                            val newId = if (remote != null && remote.stops.isNotEmpty()) {
                                repo.createTripFromPlan(
                                    title = remote.suggestedTitle,
                                    city = remote.detectedCity,
                                    daysCount = remote.suggestedDays,
                                    styleTag = "自由探索",
                                    stops = remote.stops,
                                    sourceLabel = "AI 解析"
                                )
                            } else {
                                val fallback = extractStopsLocally(rawText)
                                repo.createTripFromPlan(
                                    title = "攻略解析 · ${fallback.first}路线",
                                    city = fallback.first,
                                    daysCount = 2,
                                    styleTag = "自由探索",
                                    stops = fallback.second,
                                    sourceLabel = "游记解析"
                                )
                            }
                            parsing = false
                            showParseDialog = false
                            onOpenTrip(newId)
                        }
                    }
                )
            },
            dismissButton = {
                TextButton(enabled = !parsing, onClick = { showParseDialog = false }) {
                    Text("取消", color = InkSecondary)
                }
            }
        )
    }
}

@Composable
private fun QuickSkillPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = SurfaceSubtle,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = InkSecondary, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = InkPrimary)
        }
    }
}

private data class LocalPlanBundle(
    val city: String,
    val daysCount: Int,
    val markdown: String,
    val pois: List<AiSuggestedPoi>
)

private fun buildUniversalLocalPlan(prompt: String): LocalPlanBundle {
    if (prompt.contains("预算") || prompt.contains("清单") || prompt.contains("行李")) {
        return LocalPlanBundle(
            city = "通用出行",
            daysCount = 1,
            markdown = "多人出行实用准备清单与预算建议：\n\n1. 必备证件与电子：身份证/学生证、20000mAh 充电宝、多孔排插、相机与备用电池。\n2. 衣物与防护：舒适防滑步行鞋、薄外套、防晒霜、墨镜、便携晴雨伞。\n3. 多人 AA 建议：大额住宿与包车统一由 1 人垫付并在行程房「记账」页登记，系统会自动按最少转账次数结算。",
            pois = emptyList()
        )
    }

    val daysMatch = Regex("(\\d+)\\s*[天日]").find(prompt)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, 7)
    val matchedCity = WanderPopRepository.cityCoordsMap.keys.firstOrNull { prompt.contains(it) }
    val city = matchedCity ?: "探索目的地"
    val days = daysMatch ?: 3
    val coords = WanderPopRepository.cityCoordsMap[city] ?: (31.2304 to 121.4737)
    return LocalPlanBundle(
        city = city,
        daysCount = days,
        markdown = "为你定制 $city $days 天轻松顺路框架：\nDay 1：核心街区 CityWalk → 本地口碑老字号 → 日落观景机位\nDay 2：独立咖啡小店 → 特色市集与手作街区",
        pois = listOf(
            AiSuggestedPoi("ai_${city.hashCode()}_1", "${city}核心地标漫步", EventType.PLAY, coords.first, coords.second, "串联周边高评分打卡点"),
            AiSuggestedPoi("ai_${city.hashCode()}_2", "${city}宝藏风味小馆", EventType.RESTAURANT, coords.first + 0.015, coords.second + 0.015, "本地人常去的地道美食")
        )
    )
}

private fun extractStopsLocally(text: String): Pair<String, List<SampleStop>> {
    val city = WanderPopRepository.cityCoordsMap.keys.firstOrNull { text.contains(it) } ?: "探索目的地"
    val coords = WanderPopRepository.cityCoordsMap[city] ?: (34.2148 to 108.9658)
    val entityRegex = Regex("([\\u4e00-\\u9fa5A-Za-z0-9]{2,8}(?:咖啡馆|咖啡店|茶馆|书店|小店|餐馆|餐厅|火锅|夜市|天台|广场|公园|博物馆|步行街|小巷|古镇|沙滩|码头|塔|园))")
    val matched = entityRegex.findAll(text).map { it.groupValues[1] }.distinct().take(4).toList()
    val stops = if (matched.isNotEmpty()) {
        matched.mapIndexed { idx, name ->
            SampleStop(if (idx < 2) 1 else 2, name, EventType.PLAY, coords.first + idx * 0.004, coords.second + idx * 0.004, "${10 + (idx % 2) * 5}:00", "自动抽取地点")
        }
    } else {
        listOf(
            SampleStop(1, "${city}核心街区打卡", EventType.PLAY, coords.first, coords.second, "10:30", "自动抽取节点"),
            SampleStop(1, "${city}本地美食小店", EventType.RESTAURANT, coords.first + 0.005, coords.second + 0.005, "18:00", "自动抽取节点")
        )
    }
    return city to stops
}
