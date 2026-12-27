package com.wanderpop.app.ui.buddy

import androidx.compose.animation.core.*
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
        Box(
            Modifier.fillMaxWidth(.8f)
                .fillMaxHeight(.73f)
                .background(Brush.verticalGradient(listOf(Mint, Lime)), CircleShape)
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
    LaunchedEffect(filter) { if (filter == 2) s.refreshIncomingVisits() }
    LaunchedEffect(s.progress) { if (s.progress != "") filter = 0 }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val headingSize = if (maxWidth < 360.dp) 15 else 17
        val compact = maxHeight < 560.dp
        val stageHeight = (maxHeight - 510.dp).coerceIn(68.dp, 175.dp)
        LazyColumn(contentPadding = PaddingValues(bottom = 22.dp)) {
            item {
                Bar("串门") {
                    Tool(Icons.Rounded.Refresh, "同步串门卡片") { s.refreshFromCloud(false) }
                    Action("串门记录", bg = Color.White) { s.sheet = "串门记录" }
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
                            Action("出去串门  ↗", Modifier.weight(1.4f), Ink) { s.sheet = "意图" }
                        else Label(s.progress, 13, Leaf, true, Modifier.weight(1.4f))
                    }
                } else
                    Column(
                        Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Tag(
                            if (s.progress != "") "在外面和新朋友聊天…"
                            else s.stage.ifBlank { "在家发呆中，点我出去串门吧！" },
                            Color.White,
                            Ink,
                        )
                        key(s.stage) {
                            Mascot(Modifier.fillMaxWidth().height(stageHeight), s.progress != "") {
                                s.sheet = "宠物"
                            }
                        }
                        if (s.progress == "")
                            Action("出去串门  ↗", Modifier.width(160.dp), Ink) { s.sheet = "意图" }
                        else Label(s.progress, 14, Leaf, true, Modifier.padding(14.dp))
                    }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Label(
                        if (filter == 2) "来访战报" else "串门卡片",
                        headingSize,
                        bold = true,
                        modifier = Modifier.weight(1f),
                        lines = 1,
                    )
                    Row(Modifier.background(Fog, CircleShape).padding(3.dp)) {
                        listOf("待查看", "已聊过", "来访").forEachIndexed { i, t ->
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
                        if (filter == 2) s.incomingVisitError.ifBlank { "还没有来访记录" } else if (s.cloudSyncing) "正在同步串门卡片…" else "还没有卡片，去串个门吧",
                        color = Gray,
                        modifier = Modifier.padding(16.dp),
                    )
            }
            items(cards, key = { it.id }) { card -> VisitCard(s, card, incoming = filter == 2) }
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
    val slot = card.avatarSlot.coerceIn(0, 3)
    var expanded by remember(card.id) { mutableStateOf(false) }
    val peerId = if (incoming) card.ownerUserId else card.targetUserId
    val peerName = if (incoming) card.visitorNickname else card.targetNickname
    val peerPet = if (incoming) card.visitorPetName else card.targetPetName
    val peer = s.cloudUsers.firstOrNull { it.id == peerId }
    val visitorPet = if (incoming) card.visitorPetName else s.data.pet
    val hostPet = if (incoming) s.data.pet else card.targetPetName
    Column(
        Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            .fillMaxWidth()
            .shadow(7.dp, Round, spotColor = Leaf.copy(.19f), ambientColor = Gray.copy(.16f))
            .clip(Round)
            .background(Color.White)
            .border(1.dp, Color(0xffe1e5da), Round)
            .padding(bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(if (card.matchScore >= 88) Mint else tones[slot], Color.White)
                    )
                )
                .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Face(size = 46)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Label(if (card.matchDimensions.isEmpty()) "历史串门记录" else card.matchBadge, 15, if (card.matchScore >= 65) Leaf else Ink, true)
                val subtitleSuffix =
                    if (card.matchDimensions.isNotEmpty() && card.distanceLabel.isNotBlank()) " · ${card.distanceLabel}"
                    else ""
                Label(
                    "${peerPet}（${peerName}）$subtitleSuffix",
                    12,
                    Gray,
                    lines = 1,
                )
            }
            Box(Modifier.clickable { s.openPeerProfile(peerId) }) {
                val avatar = peer?.avatarUrl.orEmpty().ifBlank { if (incoming) "" else card.targetAvatarUrl }
                if (avatar.isNotBlank()) MyAvatar(44, avatar)
                else PetBadge(peerPet, peerId, 44)
            }
        }
        Row(
            Modifier.padding(horizontal = 14.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (card.matchDimensions.isNotEmpty()) card.tags.forEach { Tag(it, Fog, Leaf) }
        }
        if (card.matchDimensions.isNotEmpty()) {
            Column(Modifier.padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                card.matchDimensions.forEach { dimension ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Label(dimension.label, 12, Gray, modifier = Modifier.width(65.dp))
                        LinearProgressIndicator(progress = { (dimension.points.toFloat() / dimension.max.coerceAtLeast(1)).coerceIn(0f, 1f) }, modifier = Modifier.weight(1f).height(5.dp), color = Leaf, trackColor = Fog)
                        Label("${dimension.points}/${dimension.max}", 11, Gray, modifier = Modifier.padding(start = 8.dp))
                    }
                    Label(dimension.detail, 11, Gray)
                }
                Label(card.recommendation, 13, Leaf, true)
                if (!incoming) {
                    if (card.intent.isNotBlank()) Label("任务 · ${card.intent}", 12, Gray)
                    card.boundPlanId?.let { id ->
                        s.data.plans.firstOrNull { it.id == id }?.let { plan ->
                            Label("绑定行程 · ${plan.title}", 12, Gray)
                        }
                    }
                }
            }
        }
        Column(
            Modifier.padding(horizontal = 14.dp).fillMaxWidth().background(Milk, RoundedCornerShape(15.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val first = card.dialogue.firstOrNull()
            if (!expanded || card.dialogue.isEmpty()) {
                Label("$visitorPet  ${first?.visitor ?: card.petOpening}", 13)
                Label("$hostPet  ${first?.host ?: card.targetReply}", 13)
            } else {
                card.dialogue.forEachIndexed { index, round ->
                    if (index > 0) HorizontalDivider(color = Fog)
                    Label("第 ${index + 1} 轮 · ${round.round}", 12, Leaf, true)
                    Label("$visitorPet  ${round.visitor}", 13)
                    Label("$hostPet  ${round.host}", 13)
                }
            }
            if (card.dialogue.isNotEmpty()) {
                Action(
                    if (expanded) "收起分身试探实录" else "展开分身试探实录 · ${card.dialogue.size} 轮",
                    bg = Color.White,
                ) { expanded = !expanded }
            }
        }
        Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Photo(
                drawableForKey(card.spotCoverKey),
                Modifier.size(40.dp).clip(RoundedCornerShape(11.dp)),
            )
            Label(
                card.topic,
                14,
                bold = true,
                modifier = Modifier.padding(start = 10.dp),
                lines = 1,
            )
        }
        HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = Fog)
        if (!incoming) Row(
            Modifier.padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Action("礼貌略过", bg = Fog) { s.skipVisitCard(card) }
            Action(if (s.socialOpening) "正在准备…" else "先和 TA 的宠物聊聊", Modifier.weight(1f)) { s.openVisitTrialChat(card) }
        } else Label("分身已接待 · ${card.createdAt.take(10)}", 12, Gray, modifier = Modifier.padding(horizontal = 14.dp))
    }
}

@Composable
fun ConvAvatar(conv: SupaConversation, size: Int = 54) {
    when {
        conv.kind == "companion" -> Face(-1, size)
        conv.kind == "pet_trial" -> PetBadge(conv.title, conv.peerUserId.orEmpty(), size)
        conv.avatarKey.startsWith("visitor_") ->
            Face(conv.avatarKey.removePrefix("visitor_").toIntOrNull()?.coerceIn(0, 3) ?: 0, size)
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
    val preview =
        when {
            lastMsg != null && conv.kind == "group" && !lastMsg.isMine ->
                "${lastMsg.senderName}：${lastMsg.content}"
            lastMsg != null -> lastMsg.content
            else -> conv.lastMessagePreview.ifBlank { conv.topic }
        }
    val timeText =
        formatIsoTime(lastMsg?.createdAt?.ifBlank { conv.lastMessageAt } ?: conv.lastMessageAt)
    Row(
        Modifier.fillMaxWidth()
            .clip(Round)
            .background(if (conv.kind == "companion") Mint else Color.White)
            .clickable { s.openCloudChat(conv.id) }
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
                    "companion" -> Tag("专属分身", Color.White, Ink)
                    "pet_trial" -> Tag("AI 试聊", Mint, Ink)
                    "group" -> Tag("旅友群", Sky, Ink)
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
        if (!own)
            Label(
                when {
                    trial -> "AI 试聊（DeepSeek 驱动）· 只分享公开品味，对方本人不会收到消息"
                    collapsed -> "展开话题 ⌄"
                    group ->
                        "${conv.subtitle} · ${conv.topic} ${if (s.realtimeConnected) "· ● 实时" else ""}  ⌃"
                    else ->
                        "${conv.subtitle} · 聊聊${conv.topic} ${if (s.realtimeConnected) "· ● 实时" else ""}  ⌃"
                },
                12,
                Ink,
                true,
                Modifier.fillMaxWidth()
                    .background(if (trial) Mint else if (group) Sky else Peach)
                    .clickable { collapsed = !collapsed }
                    .padding(12.dp),
            )
        else
            Label(
                "DeepSeek 实时驱动 · 已加载你的偏好记忆、雷区与行程上下文",
                11,
                Leaf,
                true,
                Modifier.fillMaxWidth()
                    .background(Mint)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            )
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
                        Column(
                            Modifier.widthIn(max = 250.dp)
                                .background(
                                    if (m.isMine) Lime else if (trial) Mint else Color.White,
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
                            Label(m.content, 15)
                            if (m.audioUrl.isNotBlank()) Playback(m.audioUrl, m.content)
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
                            m.planRef?.let { planId ->
                                val idx =
                                    d.plans.indexOfFirst { it.id == planId }.takeIf { it >= 0 } ?: 0
                                Action("查看共创行程", bg = Color.White) {
                                    s.plan = idx
                                    s.open("行程详情")
                                }
                            }
                            if (own && !m.isMine && m.planRef == null && m.placeRef == null && ("行程体检" in m.content || "行程硬伤" in m.content || "记忆洞察" in m.content || "新记忆" in m.content))
                                Action(
                                    if ("体检" in m.content || "硬伤" in m.content || "调整" in m.content)
                                        "查看行程"
                                    else "确认或纠偏",
                                    bg = Mint,
                                ) {
                                    if (
                                        "体检" in m.content || "硬伤" in m.content || "调整" in m.content
                                    ) {
                                        s.plan = 0
                                        s.open("行程详情")
                                    } else s.open("记忆成长时间轴")
                                }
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
                            Modifier.widthIn(max = 250.dp)
                                .background(
                                    if (trial) Mint else Color.White,
                                    RoundedCornerShape(5.dp, 20.dp, 20.dp, 20.dp),
                                )
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Label(
                                if (streamingText.isBlank()) "${conv.title} 正在思考…"
                                else "$streamingText ▍",
                                15,
                                if (streamingText.isBlank()) Gray else Ink,
                            )
                            Tag("DeepSeek 实时生成中", Mint, Leaf)
                        }
                    }
                }
            }
        }
        val shortcuts =
            when {
                own -> listOf("排个出行计划", "查行程硬伤", "整理最近碎碎念")
                trial && messages.size <= 2 -> listOf("TA 周末爱干嘛？", "TA 最讨厌什么？", "聊聊 TA 的兴趣")
                group -> listOf("周六几点集合？", "如果下雨怎么调整？")
                else -> emptyList()
            }
        if (shortcuts.isNotEmpty()) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                shortcuts.forEach { text ->
                    Action(text, bg = Color.White) {
                        if (text == "排个出行计划") s.open("创建计划") else s.sendCloudMessage(text)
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
                placeholder = { Text("实时消息…") },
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
