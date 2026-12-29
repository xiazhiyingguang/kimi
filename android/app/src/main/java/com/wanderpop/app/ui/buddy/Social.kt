package com.wanderpop.app.ui.buddy

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.wanderpop.app.R

@Composable
fun Mascot(modifier: Modifier, moving: Boolean = false, action: () -> Unit) {
    val cycle = rememberInfiniteTransition(label = "呼吸")
    val y by
        cycle.animateFloat(
            -1f,
            1f,
            infiniteRepeatable(tween(if (moving) 380 else 1600), RepeatMode.Reverse),
            label = "浮动",
        )
    val myPetStyle = petStyleFor(-1)
    Box(
        modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                val fade =
                    Brush.verticalGradient(
                        listOf(Color.Black, Color.Transparent),
                        startY = size.height * .8f,
                        endY = size.height,
                    )
                onDrawWithContent {
                    drawContent()
                    drawRect(fade, blendMode = BlendMode.DstIn)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        // 绿帽兔兔专属青团绿光环（不受全局蓝色系影响）
        Box(
            Modifier.fillMaxWidth(.8f)
                .fillMaxHeight(.73f)
                .background(
                    Brush.verticalGradient(listOf(myPetStyle.bgSoft, myPetStyle.bgGlow)),
                    CircleShape,
                )
        )
        Image(
            painterResource(R.drawable.buddy),
            "摸摸宠物",
            Modifier.fillMaxSize()
                .graphicsLayer {
                    translationY = 6.dp.toPx() * y
                    rotationZ = y * if (moving) 7f else 1.6f
                }
                .clickable(onClick = action),
            contentScale = ContentScale.Fit,
        )
    }
}

@Composable
fun UserAvatar(user: SupaUser, size: Int = 44) {
    when {
        user.avatarUrl.isNotBlank() ->
            Photo(R.drawable.art_me, Modifier.size(size.dp).clip(CircleShape), user.avatarUrl)
        user.avatarKey.startsWith("visitor_") ->
            Face(user.avatarKey.removePrefix("visitor_").toIntOrNull()?.coerceIn(0, 3) ?: 0, size)
        else -> Photo(drawableForKey(user.avatarKey), Modifier.size(size.dp).clip(CircleShape))
    }
}

@Composable
fun Visits(s: Studio) {
    var filter by remember { mutableIntStateOf(0) }
    val cards =
        if (filter == 2) s.incomingVisits else s.cloudVisitCards.filter {
            it.status != "skipped" && (it.status == "tried") == (filter == 1)
        }
    val returningUpdates = remember(s.petEncounters, s.cloudPosts, s.data.plans) { s.returningPetUpdates() }
    LaunchedEffect(Unit) { s.clearUnseenOrganicVisits() }
    LaunchedEffect(filter) { if (filter == 2) s.refreshIncomingVisits() }
    LaunchedEffect(s.progress) { if (s.progress != "") filter = 0 }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val headingSize = if (maxWidth < 360.dp) 15 else 17
        val compact = maxHeight < 560.dp
        val stageHeight = (maxHeight - 510.dp).coerceIn(68.dp, 175.dp)
        LazyColumn(contentPadding = PaddingValues(bottom = 22.dp)) {
            item {
                Bar("串门") {
                    Tool(Icons.Rounded.Refresh, "同步串门明信片") { s.refreshFromCloud(false) }
                    Action("溜达记录", bg = Color.White) { s.sheet = "串门记录" }
                }
                if (compact) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Mascot(Modifier.weight(1f).height(83.dp), s.progress.isNotEmpty()) {
                            s.sheet = "宠物"
                        }
                        if (s.progress.isEmpty())
                            Action("出去溜达  ↗", Modifier.weight(1.4f), Ink) { s.sheet = "意图" }
                        else Label(s.progress, 13, Leaf, true, Modifier.weight(1.4f))
                    }
                } else
                    Column(
                        Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Tag(
                            if (s.progress != "") s.liveEncounter.statusLine.ifBlank { "在外面和新朋友闲聊中…" }
                            else s.stage.ifBlank { "在家发呆中，点我出去溜达吧！" },
                            Color.White,
                            Ink,
                        )
                        key(s.stage) {
                            Mascot(Modifier.fillMaxWidth().height(stageHeight), s.progress != "") {
                                s.sheet = "宠物"
                            }
                        }
                        if (s.progress == "")
                            Action("出去溜达  ↗", Modifier.width(160.dp), Ink) { s.sheet = "意图" }
                        else Label("可以随时切去逛地图，溜达完会提醒你～", 12, Gray, modifier = Modifier.padding(top = 6.dp, bottom = 8.dp))
                    }

                // 实时围观剧场：展示宠物正在进行的弹性动态聊天（SSE 流式逐轮冒出）
                if (s.liveEncounter.active) {
                    LiveEncounterTheaterCard(s, s.liveEncounter)
                }

                // 溜达趣闻 / 礼貌溜走小纸条（不合拍也不弹冷冰冰报错，而是可爱小记）
                if (filter == 0 && s.strollAnecdotes.isNotEmpty()) {
                    val latest = s.strollAnecdotes.first()
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(petStyleFor(-1).bgSoft)
                            .border(1.dp, petStyleFor(-1).bgGlow, RoundedCornerShape(16.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Face(-1, size = 30)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Label(latest.moodLabel, 11, petStyleFor(-1).accent, true)
                            Label(latest.text, 12, Ink)
                        }
                        IconButton(
                            onClick = { s.dismissAnecdote(latest.id) },
                            modifier = Modifier.size(26.dp),
                        ) {
                            Icon(Icons.Rounded.Close, "收起小记", Modifier.size(15.dp), Gray)
                        }
                    }
                }

                // 老友二次偶遇动态：以前聊过的宠物主人有同城新笔记或新动态时自然浮现
                if (filter == 0 && returningUpdates.isNotEmpty()) {
                    Column(
                        Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        returningUpdates.forEach { upd ->
                            val st = petStyleFor(upd.avatarSlot)
                            Row(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.White)
                                    .border(1.dp, st.bgGlow.copy(.7f), RoundedCornerShape(16.dp))
                                    .clickable {
                                        if (upd.relatedEntry != null) s.read(upd.relatedEntry)
                                        else s.openPeerProfile(upd.peerUserId)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(9.dp),
                            ) {
                                Face(upd.avatarSlot, size = 34)
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Tag("老友动态", st.bgSoft, st.accent)
                                        Label("${upd.peerPetName} · ${upd.peerNickname}", 12, Ink, true, lines = 1)
                                    }
                                    Label(upd.message, 12, Gray, lines = 2)
                                }
                                Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), st.accent)
                            }
                        }
                    }
                }

                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Label(
                        if (filter == 2) "上门来做客" else "带回的明信片",
                        headingSize,
                        bold = true,
                        modifier = Modifier.weight(1f),
                        lines = 1,
                    )
                    Row(Modifier.background(Fog, CircleShape).padding(3.dp)) {
                        listOf("新偶遇", "已聊过", "来访").forEachIndexed { i, t ->
                            Label(
                                t,
                                12,
                                if (i == filter) Leaf else Gray,
                                true,
                                Modifier.clip(CircleShape)
                                    .background(if (i == filter) Color.White else Color.Transparent)
                                    .clickable { filter = i }
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
                if (cards.isEmpty())
                    Label(
                        if (filter == 2) s.incomingVisitError.ifBlank { "还没有小伙伴上门来做客" } else if (s.cloudSyncing) "正在整理明信片…" else "还没有新明信片，点上面放${s.data.pet}出去溜达一圈吧",
                        color = Gray,
                        modifier = Modifier.padding(16.dp),
                    )
            }
            items(cards, key = { it.id }) { card -> VisitCard(s, card, incoming = filter == 2) }
        }
    }
}

@Composable
private fun LiveEncounterTheaterCard(s: Studio, live: LiveEncounterState) {
    val peerStyle = petStyleFor(live.avatarSlot)
    Column(
        Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
            .fillMaxWidth()
            .shadow(6.dp, RoundedCornerShape(20.dp), spotColor = Pine.copy(.14f))
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White)
            .border(1.2.dp, Pine.copy(.35f), RoundedCornerShape(20.dp))
            .padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Face(-1, size = 32)
            if (live.targetPetName.isNotBlank()) {
                Icon(Icons.Rounded.SyncAlt, null, Modifier.size(16.dp), peerStyle.accent)
                Face(live.avatarSlot, size = 32)
            } else {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Pine)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Label(
                    if (live.targetPetName.isNotBlank())
                        "${s.data.pet} 正在和「${live.targetPetName}」闲聊"
                    else
                        "${s.data.pet} 正在溜达中…",
                    14,
                    Ink,
                    true,
                    lines = 1,
                )
                Label(live.statusLine.ifBlank { "正在寻找气味相投的小伙伴…" }, 11, Gray, lines = 1)
            }
            Tag(if (live.returning) "重逢现场" else "现场围观", Mint, Pine)
        }
        if (live.turns.isNotEmpty()) {
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Wash)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                live.turns.forEach { t ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
                        Face(-1, size = 20)
                        Box(
                            Modifier.weight(1f)
                                .clip(RoundedCornerShape(4.dp, 12.dp, 12.dp, 12.dp))
                                .background(Color.White)
                                .padding(horizontal = 9.dp, vertical = 6.dp)
                        ) { Label(t.visitor, 12, Ink) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
                        Box(
                            Modifier.weight(1f)
                                .clip(RoundedCornerShape(12.dp, 4.dp, 12.dp, 12.dp))
                                .background(peerStyle.bgSoft)
                                .padding(horizontal = 9.dp, vertical = 6.dp)
                        ) { Label(t.host, 12, Ink) }
                        Face(live.avatarSlot, size = 20)
                    }
                }
            }
        }
    }
}

@Composable
private fun PetBadge(name: String, id: String, size: Int) {
    val hue = ((id.ifBlank { name }.hashCode() and Int.MAX_VALUE) % 360).toFloat()
    Box(Modifier.size(size.dp).background(Color.hsl(hue, .45f, .86f), CircleShape), contentAlignment = Alignment.Center) {
        Label(name.take(2).ifBlank { "旅宠" }, 14, Ink, true)
    }
}

@Composable
fun VisitCard(s: Studio, card: SupaVisitCard, incoming: Boolean = false) {
    var showDimensions by remember(card.id) { mutableStateOf(false) }
    var showFullDialogue by remember(card.id) { mutableStateOf(false) }
    val peerId = if (incoming) card.ownerUserId else card.targetUserId
    val peerName = if (incoming) card.visitorNickname else card.targetNickname
    val peerPet = if (incoming) card.visitorPetName else card.targetPetName
    val peer = s.cloudUsers.firstOrNull { it.id == peerId }
    val peerSlot =
        resolvePetSlot(
            avatarKey = peer?.avatarKey.orEmpty(),
            avatarSlot = card.avatarSlot,
            fallbackSeed = peerId.ifBlank { peerPet },
        )
    val peerStyle = petStyleFor(peerSlot)
    val myStyle = petStyleFor(-1)
    val visitorPet = if (incoming) card.visitorPetName else s.data.pet
    val hostPet = if (incoming) s.data.pet else card.targetPetName
    val visitorSlot = if (incoming) peerSlot else -1
    val hostSlot = if (incoming) -1 else peerSlot
    val returning = !incoming && s.isReturningPeer(peerId)
    val warmVibe = remember(card.id, returning) { OrganicVisitFormatter.warmVibeLabel(card, returning) }
    val storyLead = remember(card.id, incoming, returning, s.data.pet) {
        OrganicVisitFormatter.organicStoryLead(card, s.data.pet, incoming, returning)
    }

    Column(
        Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            .fillMaxWidth()
            .shadow(8.dp, RoundedCornerShape(22.dp), spotColor = peerStyle.accent.copy(.18f), ambientColor = Gray.copy(.14f))
            .clip(RoundedCornerShape(22.dp))
            .background(Color.White)
            .border(1.dp, peerStyle.bgGlow.copy(.75f), RoundedCornerShape(22.dp))
    ) {
        // 1. 视觉优先：顶部实景明信片头图 + 双萌宠头像 + 契合度浮动徽章
        Box(
            Modifier.fillMaxWidth()
                .height(156.dp)
        ) {
            Photo(
                drawableForKey(card.spotCoverKey),
                Modifier.fillMaxSize(),
            )
            Box(
                Modifier.fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(.18f),
                            0.45f to Color.Black.copy(.12f),
                            1f to Ink.copy(.82f),
                        )
                    )
            )
            // 左上：去考卷化的温暖默契徽章（不再赤裸显示 92% 考分，点一下仍可看「为什么推荐 TA」）
            Row(
                Modifier.align(Alignment.TopStart)
                    .padding(12.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(.94f))
                    .clickable(enabled = card.matchDimensions.isNotEmpty()) {
                        showDimensions = !showDimensions
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(13.dp), peerStyle.accent)
                Label(
                    if (card.matchDimensions.isEmpty()) "旅途明信片" else warmVibe,
                    12,
                    peerStyle.accent,
                    true,
                    lines = 1,
                )
            }
            // 右上：同城 / 距离小标
            if (card.matchDimensions.isNotEmpty() && card.distanceLabel.isNotBlank()) {
                Box(
                    Modifier.align(Alignment.TopEnd)
                        .padding(12.dp)
                        .clip(CircleShape)
                        .background(Ink.copy(.52f))
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Label(card.distanceLabel, 11, Color.White, true, lines = 1)
                }
            }
            // 底部：双萌宠合照 + 昵称 + 共同想去话题
            Row(
                Modifier.align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 13.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(Modifier.width(78.dp).height(46.dp)) {
                    Box(Modifier.align(Alignment.CenterStart)) {
                        Face(-1, size = 44)
                    }
                    Box(
                        Modifier.align(Alignment.CenterEnd)
                            .clickable { s.openPeerProfile(peerId) }
                    ) {
                        Face(peerSlot, size = 44)
                    }
                }
                Column(
                    Modifier.weight(1f).clickable { s.openPeerProfile(peerId) },
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Label("$peerPet · $peerName", 16, Color.White, true, lines = 1)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(Icons.Rounded.Place, null, Modifier.size(13.dp), peerStyle.bgGlow)
                        Label(card.topic.ifBlank { "聊聊旅行计划" }, 12, Color.White.copy(.92f), lines = 1)
                    }
                }
            }
        }

        Column(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 2. 宠物视角的一句话偶遇手账（自然讲故事，而不是冰冷打分报告）
            Label(storyLead, 14, Ink, true)

            // 精简亮点标签 + 折叠式「为什么推荐 TA ⌄」（把后台打分藏回底层）
            if (card.matchDimensions.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        card.tags.take(3).forEach { Tag(it, peerStyle.bgSoft, peerStyle.accent) }
                    }
                    Row(
                        Modifier.clip(CircleShape)
                            .background(Wash)
                            .clickable { showDimensions = !showDimensions }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Label(if (showDimensions) "收起" else "推荐理由", 11, Leaf, true, lines = 1)
                        Icon(
                            if (showDimensions) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                            null,
                            Modifier.size(14.dp),
                            Leaf,
                        )
                    }
                }

                // 渐进式展开：点击「详情」或左上角「契合度」才展开五维进度条与绑定行程
                AnimatedVisibility(
                    visible = showDimensions,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Column(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Milk)
                            .border(0.8.dp, Hairline, RoundedCornerShape(14.dp))
                            .padding(11.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        card.matchDimensions.forEach { dimension ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Label(dimension.label, 12, Ink, true, modifier = Modifier.width(56.dp))
                                LinearProgressIndicator(
                                    progress = { (dimension.points.toFloat() / dimension.max.coerceAtLeast(1)).coerceIn(0f, 1f) },
                                    modifier = Modifier.weight(1f).height(5.dp).clip(CircleShape),
                                    color = peerStyle.accent,
                                    trackColor = peerStyle.bgSoft,
                                )
                                Label("${dimension.points}/${dimension.max}", 11, Gray, modifier = Modifier.padding(start = 8.dp))
                            }
                            if (dimension.detail.isNotBlank()) {
                                Label(dimension.detail, 11, Gray)
                            }
                        }
                        if (!incoming && card.boundPlanId != null) {
                            s.data.plans.firstOrNull { it.id == card.boundPlanId }?.let { plan ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(Icons.Rounded.Map, null, Modifier.size(13.dp), peerStyle.accent)
                                    Label("关联行程：${plan.title}", 11, peerStyle.accent, true)
                                }
                            }
                        }
                    }
                }
            }

            // 3. 轻量双宠对话气泡预览（2 个小气泡 + 精致行内展开链接，取代冗长文本块和大白按钮）
            val first = card.dialogue.firstOrNull()
            val previewVisitor = first?.visitor ?: card.petOpening
            val previewHost = first?.host ?: card.targetReply
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(peerStyle.bgSoft.copy(.42f))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                // 对话气泡 1
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Face(visitorSlot, size = 24)
                    Box(
                        Modifier.weight(1f)
                            .clip(RoundedCornerShape(4.dp, 13.dp, 13.dp, 13.dp))
                            .background(Color.White)
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Label(
                            previewVisitor,
                            12,
                            Ink,
                            lines = if (showFullDialogue) Int.MAX_VALUE else 2,
                        )
                    }
                }
                // 对话气泡 2
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        Modifier.weight(1f)
                            .clip(RoundedCornerShape(13.dp, 4.dp, 13.dp, 13.dp))
                            .background(peerStyle.bgSoft)
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Label(
                            previewHost,
                            12,
                            Ink,
                            lines = if (showFullDialogue) Int.MAX_VALUE else 2,
                        )
                    }
                    Face(hostSlot, size = 24)
                }

                // 更多轮次对话（点击轻量链接平滑展开）
                AnimatedVisibility(
                    visible = showFullDialogue && card.dialogue.size > 1,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        card.dialogue.drop(1).forEachIndexed { idx, round ->
                            Row(
                                Modifier.fillMaxWidth().padding(top = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                HorizontalDivider(Modifier.weight(1f), color = peerStyle.bgGlow.copy(.5f))
                                Label(OrganicVisitFormatter.cleanRoundLabel(round.round, idx + 1), 10, peerStyle.accent, true)
                                HorizontalDivider(Modifier.weight(1f), color = peerStyle.bgGlow.copy(.5f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.Top) {
                                Face(visitorSlot, size = 22)
                                Box(
                                    Modifier.weight(1f)
                                        .clip(RoundedCornerShape(4.dp, 12.dp, 12.dp, 12.dp))
                                        .background(Color.White)
                                        .padding(horizontal = 9.dp, vertical = 6.dp)
                                ) { Label(round.visitor, 12, Ink) }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.Top) {
                                Box(
                                    Modifier.weight(1f)
                                        .clip(RoundedCornerShape(12.dp, 4.dp, 12.dp, 12.dp))
                                        .background(peerStyle.bgSoft)
                                        .padding(horizontal = 9.dp, vertical = 6.dp)
                                ) { Label(round.host, 12, Ink) }
                                Face(hostSlot, size = 22)
                            }
                        }
                    }
                }

                if (card.dialogue.size > 1 || previewVisitor.length > 34 || previewHost.length > 34) {
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable { showFullDialogue = !showFullDialogue }
                            .padding(top = 2.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Label(
                            if (showFullDialogue) "收起闲聊"
                            else "看完整闲聊（${card.dialogue.size.coerceAtLeast(1)} 段）",
                            11,
                            peerStyle.accent,
                            true,
                        )
                        Icon(
                            if (showFullDialogue) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.ChevronRight,
                            null,
                            Modifier.size(15.dp),
                            peerStyle.accent,
                        )
                    }
                }
            }

            // 4. 低门槛破冰操作栏：支持直接围绕「共同想去的地点」自然搭话！
            if (!incoming) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.height(42.dp)
                            .clip(CircleShape)
                            .background(Wash)
                            .clickable { s.skipVisitCard(card) }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Label("略过", 13, Gray, true)
                    }
                    if (card.spotPlace.isNotBlank()) {
                        Row(
                            Modifier.height(42.dp)
                                .clip(CircleShape)
                                .background(Mint)
                                .clickable { s.openSpotIcebreaker(card) }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Rounded.Place, null, Modifier.size(15.dp), Pine)
                            Label("我也想去", 13, Pine, true, lines = 1)
                        }
                    }
                    Row(
                        Modifier.weight(1f)
                            .height(42.dp)
                            .clip(CircleShape)
                            .background(Pine)
                            .clickable { s.openVisitTrialChat(card) }
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(Icons.Rounded.ChatBubbleOutline, null, Modifier.size(16.dp), Color.White)
                        Spacer(Modifier.width(5.dp))
                        Label(
                            if (s.socialOpening) "准备中…" else "和 $peerPet 聊聊",
                            13,
                            Color.White,
                            true,
                            lines = 1,
                        )
                    }
                }
            } else {
                Label("分身已热情接待 · ${card.createdAt.take(10)}", 11, Gray)
            }
        }
    }
}

@Composable
fun ConvAvatar(conv: SupaConversation, size: Int = 54) {
    when {
        conv.kind == "companion" -> Face(-1, size)
        conv.kind == "pet_trial" -> {
            val slot = resolvePetSlot(conv.avatarKey, conv.avatarSlot, conv.peerUserId.orEmpty().ifBlank { conv.title })
            Face(slot, size)
        }
        conv.avatarKey.startsWith("visitor_") ->
            Face(conv.avatarKey.removePrefix("visitor_").toIntOrNull()?.coerceIn(0, 3) ?: 0, size)
        conv.avatarKey.isBlank() || conv.avatarKey == "buddy" -> {
            val slot = resolvePetSlot(conv.avatarKey, conv.avatarSlot, conv.peerUserId.orEmpty().ifBlank { conv.title })
            Face(slot, size)
        }
        else -> Photo(drawableForKey(conv.avatarKey), Modifier.size(size.dp).clip(CircleShape))
    }
}

@Composable
fun Inbox(s: Studio) {
    var filter by remember { mutableIntStateOf(0) }
    var search by remember { mutableStateOf(false) }
    var q by remember { mutableStateOf("") }
    var showCreateGroup by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (s.cloudConversations.isEmpty()) s.refreshFromCloud(true) }
    val companion = s.cloudConversations.firstOrNull { it.kind == "companion" }
    val others =
        s.cloudConversations
            .filter { it.kind != "companion" }
            .filter { conv ->
                val matchesTab =
                    when (filter) {
                        1 -> conv.kind == "pet_trial"
                        2 -> conv.kind == "direct"
                        3 -> conv.kind == "group"
                        else -> true
                    }
                val matchesQuery =
                    q.isBlank() ||
                        conv.title.contains(q.trim(), ignoreCase = true) ||
                        conv.lastMessagePreview.contains(q.trim(), ignoreCase = true)
                matchesTab && matchesQuery
            }

    Column {
        Bar("聊天") {
            if (s.realtimeConnected) Tag("● 实时", Mint, Leaf)
            Tool(Icons.Rounded.GroupAdd, "新建旅友群") { showCreateGroup = true }
            Tool(Icons.Rounded.Search, "搜索") {
                search = !search
                q = ""
            }
        }
        Column(
            Modifier.padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (search) Field("搜索会话或消息", q) { q = it }
            Choices(listOf("全部", "试聊宠物", "真人好友", "旅友群聊"), filter) { filter = it }
            if (companion != null) ChatRow(s, companion)
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                if (others.isEmpty() && s.cloudSyncing) {
                    item {
                        Label(
                            "正在从 Supabase 加载旅友会话…",
                            color = Gray,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
                items(others, key = { it.id }) { conv -> ChatRow(s, conv) }
            }
        }
    }

    if (showCreateGroup) {
        CreateGroupDialog(
            users = s.cloudUsers.filter { it.id != s.authUserId },
            onDismiss = { showCreateGroup = false },
            onCreate = { name, ids, topic ->
                showCreateGroup = false
                s.createGroupChat(name, ids, topic)
            },
        )
    }
}

@Composable
private fun CreateGroupDialog(
    users: List<SupaUser>,
    onDismiss: () -> Unit,
    onCreate: (String, List<String>, String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var topic by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth()
                .heightIn(max = 560.dp)
                .clip(Round)
                .background(Milk)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("发起旅友群聊", 19, bold = true, modifier = Modifier.weight(1f))
                TextButton(onDismiss) { Text("取消") }
            }
            Field("群聊名称（如 西安周末慢逛小分队）", name) { name = it }
            Field("群聊主题（可选）", topic) { topic = it }
            Label("选择要邀请的旅友（已选 ${selected.size} 人）", 13, Gray, true)
            LazyColumn(
                modifier = Modifier.weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(users, key = { it.id }) { u ->
                    val picked = u.id in selected
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (picked) Mint else Color.White)
                            .clickable { selected = selected.flip(u.id) }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        UserAvatar(u, 36)
                        Column(Modifier.weight(1f)) {
                            Label(u.nickname, 14, Ink, true, lines = 1)
                            Label("${u.homeCity} · 宠物 ${u.petName}", 11, Gray, lines = 1)
                        }
                        Icon(
                            if (picked) Icons.Rounded.CheckCircle
                            else Icons.Rounded.RadioButtonUnchecked,
                            null,
                            tint = if (picked) Leaf else Color.LightGray,
                        )
                    }
                }
            }
            Action("创建群聊", Modifier.fillMaxWidth(), Ink) {
                if (name.trim().length >= 2 && selected.isNotEmpty()) {
                    onCreate(name.trim(), selected.toList(), topic.trim())
                }
            }
        }
    }
}

@Composable
fun GroupManageMenu(s: Studio) {
    val conv = s.activeConversation() ?: return
    val memberIds = s.groupMembersByConv[conv.id].orEmpty().map { it.userId }.toSet()
    val members = s.cloudUsers.filter { it.id in memberIds }
    val invitable = s.cloudUsers.filter { it.id !in memberIds && it.id != s.authUserId }
    var renameDraft by remember(conv.id) { mutableStateOf(conv.title) }
    var inviteOpen by remember { mutableStateOf(false) }

    Label("群聊管理 · ${conv.title}", 20, bold = true)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.weight(1f)) { Field("修改群名称", renameDraft) { renameDraft = it } }
        Action("保存", bg = Mint) {
            if (renameDraft.trim().length >= 2) {
                s.renameGroupChat(conv.id, renameDraft)
            }
        }
    }
    Label("群成员（${members.size.coerceAtLeast(1)} 人 · 点击头像查看主页）", 13, Gray, true)
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        members.forEach { u ->
            Column(
                Modifier.width(56.dp).clickable(enabled = u.id != s.authUserId) {
                    s.sheet = ""
                    s.openPeerProfile(u.id)
                },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                UserAvatar(u, 44)
                Label(u.nickname, 11, Ink, lines = 1)
            }
        }
    }
    if (invitable.isNotEmpty()) {
        Option(if (inviteOpen) "收起邀请列表" else "邀请更多旅友入群", Icons.Rounded.PersonAdd, Sky) {
            inviteOpen = !inviteOpen
        }
        if (inviteOpen) {
            invitable.take(8).forEach { u ->
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White)
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    UserAvatar(u, 34)
                    Column(Modifier.weight(1f)) {
                        Label(u.nickname, 14, Ink, true)
                        Label(u.homeCity, 11, Gray)
                    }
                    Action("邀请", bg = Lime) { s.inviteToGroup(conv.id, listOf(u.id)) }
                }
            }
        }
    }
    Option("清空本群聊天记录", Icons.Rounded.DeleteOutline, Fog) {
        s.sheet = ""
        s.clearChatHistory(conv.id)
    }
    Action("退出该群聊", Modifier.fillMaxWidth(), Peach) {
        s.sheet = ""
        s.leaveGroupChat(conv.id)
    }
}

@Composable
fun PeerProfile(s: Studio) {
    val user = s.cloudUsers.firstOrNull { it.id == s.viewingPeerId }
    if (user == null) {
        Column {
            Bar("旅友主页", s::back)
            Label("未找到该旅友资料", color = Gray, modifier = Modifier.padding(20.dp))
        }
        return
    }
    val following = s.isFollowing(user.id)
    val followers = s.followerCount(user.id)
    val followings = s.followingCount(user.id)
    val userPosts = s.cloudPosts.filter { it.authorId == user.id }

    Column {
        Bar(user.nickname, s::back)
        Body(Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                UserAvatar(user, 76)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Label(user.nickname, 22, Ink, true)
                    Label("${user.homeCity} · 宠物分身「${user.petName}」", 13, Leaf, true)
                    if (user.bio.isNotBlank()) Label(user.bio, 13, Gray)
                }
            }
            Row(
                Modifier.fillMaxWidth()
                    .clip(Round)
                    .background(Color.White)
                    .padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                listOf("公开日记" to userPosts.size, "粉丝" to followers, "关注" to followings).forEach {
                    (label, cnt) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Label(cnt.toString(), 19, Ink, true)
                        Label(label, 12, Gray)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Action(
                    if (following) "已关注 ✓" else "＋ 关注",
                    Modifier.weight(1f),
                    if (following) Fog else Lime,
                ) {
                    s.toggleFollow(user.id)
                }
                Action("发私信", Modifier.weight(1f), Ink) { s.startDirectChatWith(user.id) }
            }
            Label("TA 的公开旅行日记（${userPosts.size}）", 16, Ink, true)
            if (userPosts.isEmpty()) {
                Label("TA 还没有公开日记", 13, Gray)
            } else {
                userPosts.forEach { e ->
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(Round)
                            .background(Color.White)
                            .clickable { s.read(e) }
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Photo(
                            e.image,
                            Modifier.size(72.dp).clip(RoundedCornerShape(14.dp)),
                            e.photos.firstOrNull(),
                        )
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Label(e.title, 15, Ink, true, lines = 2)
                            Label(
                                "📍 ${e.city} · ${e.place}   ♥ ${e.hearts()}",
                                12,
                                Gray,
                                lines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ChatRow(s: Studio, conv: SupaConversation) {
    val lastMsg = s.messagesFor(conv.id).lastOrNull()
    val rawPreview =
        when {
            lastMsg != null && conv.kind == "group" && !lastMsg.isMine ->
                "${lastMsg.senderName}：${lastMsg.content}"
            lastMsg != null -> lastMsg.content
            else -> conv.lastMessagePreview.ifBlank { conv.topic }
        }
    val preview = cleanWpPreview(rawPreview)
    val timeText =
        formatIsoTime(lastMsg?.createdAt?.ifBlank { conv.lastMessageAt } ?: conv.lastMessageAt)
    val rowPetStyle =
        when (conv.kind) {
            "companion" -> petStyleFor(-1)
            "pet_trial" ->
                petStyleFor(
                    resolvePetSlot(
                        conv.avatarKey,
                        conv.avatarSlot,
                        conv.peerUserId.orEmpty().ifBlank { conv.title },
                    )
                )
            else -> null
        }
    Row(
        Modifier.fillMaxWidth()
            .clip(Round)
            .background(if (conv.kind == "companion") petStyleFor(-1).bgSoft else Color.White)
            .clickable {
                if (conv.kind == "companion") {
                    s.aiFocusPlanId = ""
                }
                s.openCloudChat(conv.id)
            }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ConvAvatar(conv, 54)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Label(conv.title, 16, bold = true, lines = 1, modifier = Modifier.weight(1f, false))
                when (conv.kind) {
                    "companion" -> Tag("专属分身", Color.White, petStyleFor(-1).accent)
                    "pet_trial" ->
                        Tag(
                            "AI 试聊",
                            rowPetStyle?.bgSoft ?: Mint,
                            rowPetStyle?.accent ?: Ink,
                        )
                    "group" -> Tag("旅友群", Sky, Leaf)
                }
            }
            Label(preview, 13, Gray, lines = 1)
        }
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Label(timeText, 11, Gray)
            if (conv.unreadCount > 0) Tag(conv.unreadCount.toString(), Red, Color.White)
        }
    }
}

@Composable
fun Conversation(s: Studio, voice: Voice) {
    val conv = s.activeConversation()
    if (conv == null) {
        Column {
            Bar("聊天", s::back)
            Label("会话不存在或正在加载", color = Gray, modifier = Modifier.padding(20.dp))
        }
        return
    }
    val own = conv.kind == "companion"
    val trial = conv.kind == "pet_trial"
    val group = conv.kind == "group"
    val chatPetStyle =
        when {
            own -> petStyleFor(-1)
            trial ->
                petStyleFor(
                    resolvePetSlot(
                        conv.avatarKey,
                        conv.avatarSlot,
                        conv.peerUserId.orEmpty().ifBlank { conv.title },
                    )
                )
            else -> null
        }
    val d = s.data
    val messages = s.messagesFor(conv.id)
    var input by remember { mutableStateOf("") }
    var collapsed by remember { mutableStateOf(false) }
    val scroll = rememberLazyListState()

    val isStreamingHere = s.aiStreamingConvId == conv.id
    val streamingText = if (isStreamingHere) s.aiStreamingText else ""

    // One-shot sync on room entry; live updates arrive immediately via SupabaseRealtimeClient
    // WebSocket!
    LaunchedEffect(conv.id) { s.pollActiveConversation() }
    LaunchedEffect(messages.size, isStreamingHere, streamingText.length) {
        val total = messages.size + if (isStreamingHere) 1 else 0
        if (total > 0) scroll.animateScrollToItem(total - 1)
    }

    Column {
        Bar(conv.title, s::back) {
            when {
                own -> Action("记忆档案") { s.open("记忆成长时间轴") }
                trial -> {
                    val peerId = conv.peerUserId
                    val alreadyFriend =
                        peerId != null &&
                            s.cloudConversations.any {
                                it.kind == "direct" && it.peerUserId == peerId
                            }
                    Action(if (s.socialOpening) "准备中…" else if (alreadyFriend) "真人聊天" else "想认识本人") { s.unlockRealChat(conv) }
                }
                else -> {
                    if (conv.kind == "direct" && !conv.peerUserId.isNullOrBlank()) {
                        Tool(Icons.Rounded.Person, "对方主页") { s.openPeerProfile(conv.peerUserId) }
                    }
                    Tool(Icons.Rounded.MoreHoriz, "更多") { s.sheet = "更多" }
                }
            }
        }
        val peerIsBot =
            conv.kind == "direct" &&
                s.cloudUsers.firstOrNull { it.id == conv.peerUserId }?.isBot == true
        if (!own)
            Label(
                when {
                    trial -> "宠物试聊 · 只分享公开品味，对方本人不会收到消息"
                    collapsed -> "展开话题 ⌄"
                    group ->
                        "${conv.subtitle} · 话题：${conv.topic}${if (s.realtimeConnected) " · ● 在线" else ""}  ⌃"
                    peerIsBot ->
                        "体验旅友（模拟互动） · 话题：${conv.topic}  ⌃"
                    else ->
                        "${conv.subtitle} · 话题：${conv.topic}${if (s.realtimeConnected) " · ● 在线" else ""}  ⌃"
                },
                12,
                if (trial) (chatPetStyle?.accent ?: Ink) else Ink,
                true,
                Modifier.fillMaxWidth()
                    .background(if (trial) (chatPetStyle?.bgSoft ?: Mint) else if (group) Sky else Peach)
                    .clickable { collapsed = !collapsed }
                    .padding(12.dp),
            )
        else {
            val focusedPlan =
                s.aiFocusPlanId.takeIf { it.isNotBlank() }?.let { fid ->
                    s.data.plans.firstOrNull { it.id == fid }
                }
            Column(
                Modifier.fillMaxWidth()
                    .background(petStyleFor(-1).bgSoft)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Label(
                    if (focusedPlan != null)
                        "已附上行程上下文，仅在你问行程问题时参考 · 点 × 可取消"
                    else
                        "可以问我美食去处、实时天气、预算或行程调整",
                    11,
                    petStyleFor(-1).accent,
                    true,
                    lines = 1,
                )
                if (focusedPlan != null) {
                    Row(
                        Modifier.clip(CircleShape)
                            .background(Color.White)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(Icons.Rounded.Map, null, Modifier.size(13.dp), Pine)
                        Label(
                            "行程上下文：${focusedPlan.title}（${focusedPlan.dates}）",
                            11,
                            Pine,
                            true,
                            Modifier.weight(1f, false),
                            lines = 1,
                        )
                        Icon(
                            Icons.Rounded.Close,
                            "取消锁定行程",
                            Modifier.size(14.dp).clickable { s.aiFocusPlanId = "" },
                            Gray,
                        )
                    }
                }
            }
        }
        if (conv.kind == "direct") conv.icebreaker?.let { brief ->
            var briefExpanded by remember(conv.id) { mutableStateOf(true) }
            Column(Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 14.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(Modifier.fillMaxWidth().clickable { briefExpanded = !briefExpanded }, verticalAlignment = Alignment.CenterVertically) {
                    Label("双宠破冰简报", 15, Leaf, true, Modifier.weight(1f))
                    Label(if (briefExpanded) "收起 ⌃" else "展开 ⌄", 12, Gray)
                }
                if (briefExpanded) {
                    if (brief.commonPoints.isEmpty()) Label("暂未核实共同偏好，可以从旅行兴趣开始聊。", 12, Gray)
                    brief.commonPoints.forEach { Label("• $it", 12, Ink) }
                    if (brief.suggestedPlace.isNotBlank()) {
                        Label("推荐交流地点 · ${brief.suggestedPlace}", 13, Leaf, true)
                        brief.placeRef?.let { ref -> s.findEntry(ref)?.let { entry ->
                            Action("加入我的行程", bg = Fog) { s.add(entry) }
                        } }
                    }
                    brief.openers.forEach { opener ->
                        TextButton(onClick = { s.sendCloudMessage(opener) }, contentPadding = PaddingValues(0.dp)) {
                            Text(opener, color = Leaf, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            scroll,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(messages, key = { it.id }) { m ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = if (m.isMine) Arrangement.End else Arrangement.Start,
                ) {
                    if (!m.isMine) {
                        val senderUser = s.cloudUsers.firstOrNull { it.id == m.senderId }
                        Box(
                            Modifier.clickable(
                                enabled = !own && !trial && m.senderId != s.authUserId
                            ) {
                                s.openPeerProfile(m.senderId)
                            }
                        ) {
                            if (group && senderUser != null) {
                                UserAvatar(senderUser, 38)
                            } else {
                                ConvAvatar(conv, 38)
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                    }
                    Column(horizontalAlignment = if (m.isMine) Alignment.End else Alignment.Start) {
                        if (group && !m.isMine) {
                            Label(
                                m.senderName,
                                11,
                                Gray,
                                modifier = Modifier.padding(start = 4.dp, bottom = 3.dp),
                            )
                        }
                        val (cleanContent, wpMeta) = remember(m.id, m.content) { extractWpContent(m.content) }
                        val hasRichCards = !wpMeta?.places.isNullOrEmpty() || (wpMeta?.change?.items?.isNotEmpty() == true)
                        val useMarkdown =
                            !m.isMine &&
                                (own || trial || cleanContent.contains("**") || cleanContent.contains("### ") || cleanContent.contains("\n- "))
                        val msgSources =
                            (wpMeta?.sources?.takeIf { it.isNotEmpty() } ?: s.messageWebSources[m.id].orEmpty())
                        Column(
                            Modifier.widthIn(max = if (hasRichCards) 320.dp else if (useMarkdown) 288.dp else 256.dp)
                                .background(
                                    if (m.isMine) Lime else if (trial) (chatPetStyle?.bgSoft ?: Mint) else Color.White,
                                    RoundedCornerShape(
                                        if (m.isMine) 20.dp else 5.dp,
                                        if (m.isMine) 5.dp else 20.dp,
                                        20.dp,
                                        20.dp,
                                    ),
                                )
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (cleanContent.isNotBlank()) {
                                if (useMarkdown) {
                                    MarkdownText(
                                        markdown = cleanContent,
                                        textColor = Ink,
                                        accentColor = if (own) petStyleFor(-1).accent else (chatPetStyle?.accent ?: Pine),
                                        codeBgColor = if (own) petStyleFor(-1).bgSoft else Mint,
                                        fontSizeSp = 15,
                                    )
                                } else {
                                    Label(cleanContent, 15)
                                }
                            }
                            if (msgSources.isNotEmpty()) {
                                WebSourcesCard(msgSources)
                            }
                            if (m.audioUrl.isNotBlank()) Playback(m.audioUrl, cleanContent)
                            if (wpMeta != null && wpMeta.places.isNotEmpty()) {
                                wpMeta.places.forEach { placeCard ->
                                    WpPlaceCardItem(s, placeCard)
                                }
                            } else {
                                m.placeRef?.let { ref ->
                                    s.findEntry(ref)?.let { e ->
                                        Column(
                                            Modifier.fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(Milk)
                                                .clickable { s.read(e) }
                                                .padding(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Photo(
                                                e.image,
                                                Modifier.fillMaxWidth().height(104.dp).clip(Round),
                                                e.photos.firstOrNull(),
                                            )
                                            Label("📍 ${e.place} · ${e.city}", 13, Ink, true, lines = 1)
                                            Action(
                                                if (e.id in d.saved) "已收藏地点" else "收藏地点",
                                                bg = Color.White,
                                            ) {
                                                s.toggleSave(e)
                                            }
                                            Action("＋ 加入我的行程", bg = Color.White) { s.add(e) }
                                        }
                                    }
                                }
                            }
                            val wpChange = wpMeta?.change
                            if (wpChange != null && wpChange.items.isNotEmpty()) {
                                if (m.id in s.dismissedAiChangeIds) {
                                    Label(
                                        "已忽略这份修改建议 · 点击恢复",
                                        12,
                                        Gray,
                                        modifier =
                                            Modifier.clip(RoundedCornerShape(8.dp))
                                                .clickable { s.toggleDismissAiChange(m.id) }
                                                .padding(vertical = 4.dp),
                                    )
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        WpTripChangeCard(s, m.id, wpChange, wpMeta.auditScore)
                                        Label(
                                            "忽略此建议",
                                            11,
                                            Gray,
                                            modifier =
                                                Modifier.align(Alignment.End)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable { s.toggleDismissAiChange(m.id) }
                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                            m.planRef?.let { planId ->
                                if (wpChange == null) {
                                    Action("查看对应行程", bg = Color.White) {
                                        val idx = d.plans.indexOfFirst { it.id == planId }
                                        if (idx >= 0) {
                                            s.plan = idx
                                            s.open("行程详情")
                                        } else s.hint("这份行程暂未同步或已删除")
                                    }
                                }
                            }
                            if (own && !m.isMine && m.planRef == null && m.placeRef == null && wpChange == null && (cleanContent.contains("体检") || cleanContent.contains("硬伤") || cleanContent.contains("记忆洞察") || cleanContent.contains("新记忆")))
                                Action(
                                    if (cleanContent.contains("体检") || cleanContent.contains("硬伤") || cleanContent.contains("调整"))
                                        "查看关联行程"
                                    else "确认或纠偏",
                                    bg = Mint,
                                ) {
                                    if (
                                        cleanContent.contains("体检") || cleanContent.contains("硬伤") || cleanContent.contains("调整")
                                    ) {
                                        val targetIdx = d.plans.indexOfFirst { p -> p.id == s.aiFocusPlanId }
                                            .takeIf { it >= 0 }
                                            ?: d.plans.indexOfFirst { p -> p.status != "已完成" }
                                        if (targetIdx >= 0) {
                                            s.plan = targetIdx
                                            s.open("行程详情")
                                        } else s.hint("暂无关联行程，请先在行程页选择")
                                    } else s.open("记忆成长时间轴")
                                }
                        }
                        if (wpMeta != null && wpMeta.followups.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            WpFollowupChips(s, wpMeta.followups)
                        }
                    }
                    if (m.isMine) {
                        Spacer(Modifier.width(8.dp))
                        MyAvatar(38, d.avatarUrl)
                    }
                }
            }
            if (isStreamingHere) {
                item(key = "ai_streaming_bubble") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                        ConvAvatar(conv, 38)
                        Spacer(Modifier.width(6.dp))
                        Column(
                            Modifier.widthIn(max = 288.dp)
                                .background(
                                    if (trial) (chatPetStyle?.bgSoft ?: Mint) else Color.White,
                                    RoundedCornerShape(5.dp, 20.dp, 20.dp, 20.dp),
                                )
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (streamingText.isBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    CircularProgressIndicator(
                                        Modifier.size(14.dp),
                                        strokeWidth = 2.dp,
                                        color = if (own) petStyleFor(-1).accent else Pine,
                                    )
                                    Label(
                                        s.aiStreamingStage.ifBlank { "${conv.title} 正在思考…" },
                                        14,
                                        Gray,
                                    )
                                }
                            } else {
                                MarkdownText(
                                    markdown = streamingText,
                                    textColor = Ink,
                                    accentColor = if (own) petStyleFor(-1).accent else (chatPetStyle?.accent ?: Pine),
                                    codeBgColor = if (own) petStyleFor(-1).bgSoft else Mint,
                                    fontSizeSp = 15,
                                    isStreaming = true,
                                )
                            }
                            if (s.aiStreamingSources.isNotEmpty()) {
                                WebSourcesCard(s.aiStreamingSources)
                            }
                        }
                    }
                }
            }
        }
        val shortcuts =
            when {
                own -> listOf("今日天气与穿衣", "排个出行计划", "查行程硬伤", "整理最近碎碎念")
                trial && messages.size <= 2 -> listOf("TA 周末爱干嘛？", "TA 最讨厌什么？", "聊聊 TA 的兴趣")
                group -> listOf("周六几点集合？", "如果下雨怎么调整？")
                else -> emptyList()
            }
        if (shortcuts.isNotEmpty() || own) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (own) {
                    Row(
                        Modifier.clip(CircleShape)
                            .background(if (s.aiWebSearchEnabled) Pine else Color.White)
                            .border(
                                1.dp,
                                if (s.aiWebSearchEnabled) Pine else Hairline,
                                CircleShape,
                            )
                            .clickable { s.toggleAiWebSearch() }
                            .padding(horizontal = 11.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Language,
                            "实时检索",
                            Modifier.size(14.dp),
                            if (s.aiWebSearchEnabled) Color.White else Gray,
                        )
                        Label(
                            if (s.aiWebSearchEnabled) "实时检索·按需" else "实时检索·关",
                            12,
                            if (s.aiWebSearchEnabled) Color.White else Gray,
                            true,
                        )
                    }
                }
                shortcuts.forEach { text ->
                    Action(text, bg = Color.White) {
                        if (text == "排个出行计划") s.open("创建计划")
                        else if (text == "今日天气与穿衣") s.sendCloudMessage("帮我查一下今天当地实时天气和穿衣、出行建议")
                        else s.sendCloudMessage(text)
                    }
                }
            }
        }
        Row(
            Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (!trial)
                Tool(if (own) Icons.Rounded.Mic else Icons.Rounded.Add, "更多输入") {
                    if (own) voice.begin(true) else s.sheet = "更多"
                }
            TextField(
                input,
                { input = it },
                Modifier.weight(1f),
                placeholder = { Text("说点什么…") },
                shape = Round,
                maxLines = 4,
                colors =
                    TextFieldDefaults.colors(
                        unfocusedContainerColor = Color.White,
                        focusedContainerColor = Color.White,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
            )
            Tool(Icons.Rounded.ArrowUpward, "发送", Lime) {
                if (input.isNotBlank()) {
                    s.sendCloudMessage(input.trim())
                    input = ""
                }
            }
        }
    }
}
