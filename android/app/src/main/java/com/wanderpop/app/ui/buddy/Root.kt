package com.wanderpop.app.ui.buddy

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BuddyApp(s: Studio = viewModel()) {
    MaterialTheme(
        colorScheme =
            lightColorScheme(
                primary = Leaf,
                onPrimary = Color.White,
                primaryContainer = Mint,
                onPrimaryContainer = Ink,
                secondary = Leaf,
                onSecondary = Color.White,
                secondaryContainer = Mint,
                onSecondaryContainer = Ink,
                tertiary = Leaf,
                onTertiary = Color.White,
                tertiaryContainer = Fog,
                onTertiaryContainer = Ink,
                background = Milk,
                onBackground = Ink,
                surface = Milk,
                onSurface = Ink,
                surfaceTint = Leaf,
                surfaceVariant = Fog,
                onSurfaceVariant = Gray,
                surfaceContainerLowest = Color.White,
                surfaceContainerLow = Milk,
                surfaceContainer = Fog,
                surfaceContainerHigh = Fog,
                surfaceContainerHighest = Fog,
                surfaceBright = Color.White,
                surfaceDim = Fog,
                inverseSurface = Ink,
                inverseOnSurface = Milk,
                inversePrimary = Mint,
                outline = Gray,
                outlineVariant = Fog,
                scrim = Color.Black,
            )
    ) {
        val page = s.stack.lastOrNull()
        val tabs = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
        val voice = rememberVoice(s)
        BackHandler(page != null || s.sheet != "" || voice.active) {
            if (voice.active) voice.finish(false) else s.back()
        }
        Box(Modifier.fillMaxSize().background(Milk).safeDrawingPadding().imePadding()) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).clipToBounds()) {
                    key(s.signedIn, page, s.tab) {
                        when {
                            !s.signedIn -> AuthScreen(s)
                            !s.data.ready -> Welcome(s)
                            page == "日记" -> Detail(s)
                            page == "对话" -> Conversation(s, voice)
                            page == "旅友主页" -> PeerProfile(s)
                            page == "记笔记" || page == "记录此刻" -> Editor(s, page)
                            page == "创建计划" -> CreatePlan(s)
                            page == "行程详情" -> Route(s)
                            page == "设置" -> Settings(s)
                            page != null -> Preferences(s, page)
                            else ->
                                tabs.SaveableStateProvider(s.tab) {
                                    when (s.tab) {
                                        0 -> Explore(s)
                                        1 -> Visits(s)
                                        2 -> Inbox(s)
                                        else -> Profile(s)
                                    }
                                }
                        }
                    }
                }
                if (page == null && s.signedIn && s.data.ready) Dock(s, voice)
            }
            if (s.sheet == "快捷") {
                CaptureMenu(s, voice)
            } else if (s.sheet.isNotBlank()) {
                ModalBottomSheet(
                    onDismissRequest = {
                        s.sheet = ""
                        s.draftStop = null
                        s.draftEntry = null
                    },
                    containerColor = Milk,
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                ) {
                    Body(Modifier.imePadding()) { key(s.sheet) { Menu(s) } }
                }
            }
            if (voice.active || voice.holding) VoiceOverlay(voice)
            else if (voice.problem.isNotEmpty()) VoiceFallback(voice)
        }
    }
}

@Composable
fun Dock(s: Studio, voice: Voice) {
    val view = LocalView.current
    val icons =
        listOf(
            Icons.Rounded.Explore,
            Icons.Rounded.Pets,
            Icons.Rounded.ChatBubble,
            Icons.Rounded.Person,
        )
    Row(
        Modifier.fillMaxWidth()
            .shadow(
                12.dp,
                RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
                spotColor = Gray.copy(.18f),
            )
            .background(Color.White)
            .height(DockHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf("探索", "串门", "聊天", "我的").forEachIndexed { i, label ->
            if (i == 2) {
                Box(
                    Modifier.size(54.dp)
                        .background(Lime, CircleShape)
                        .border(1.dp, Pine.copy(.18f), CircleShape)
                        .semantics {
                            onClick("发布") {
                                s.sheet = "快捷"
                                true
                            }
                        }
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                val hold = awaitLongPressOrCancellation(down.id)
                                if (hold == null) {
                                    if (currentEvent.changes.none { it.pressed || it.isConsumed })
                                        s.sheet = "快捷"
                                } else {
                                    voice.startHold()
                                    view.performHapticFeedback(
                                        android.view.HapticFeedbackConstants.LONG_PRESS
                                    )
                                    try {
                                        val released =
                                            drag(hold.id) { change ->
                                                val p = change.position - down.position
                                                val next =
                                                    when {
                                                        p.y > 24.dp.toPx() -> 3
                                                        p.y < -34.dp.toPx() &&
                                                            p.x < -42.dp.toPx() -> 1
                                                        p.y < -34.dp.toPx() && p.x > 42.dp.toPx() ->
                                                            2
                                                        else -> 0
                                                    }
                                                if (next != voice.target)
                                                    view.performHapticFeedback(
                                                        android.view.HapticFeedbackConstants
                                                            .CLOCK_TICK
                                                    )
                                                voice.target = next
                                                change.consume()
                                            }
                                        voice.releaseHold(released)
                                    } finally {
                                        if (voice.holding) voice.releaseHold(false)
                                    }
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Add, "发布", Modifier.size(30.dp), Pine)
                }
            }
            val active = i == s.tab
            val tint = if (active) Pine else Color(0xff686b72)
            Column(
                Modifier.weight(1f).clickable { s.tab = i }.padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box {
                    Icon(icons[i], null, Modifier.size(24.dp), tint)
                    if (i == 2 && s.totalUnreadCount() > 0)
                        Box(
                            Modifier.align(Alignment.TopEnd).size(9.dp).background(Red, CircleShape)
                        )
                }
                Label(label, 11, tint, active)
            }
        }
    }
}

@Composable
fun Menu(s: Studio) {
    val d = s.data
    when (s.sheet) {
        "宠物" -> {
            Label(d.pet, 24, bold = true)
            val style = listOf("热情破冰官", "挑剔美食家", "佛系慢游党")[(d.prefs["社交性格"] ?: 0f).toInt().coerceIn(0, 2)]
            val strict = listOf("随和", "均衡", "严格")[(d.prefs["把关严格度"] ?: 1f).toInt().coerceIn(0, 2)]
            Label("$style · ${strict}把关 · ${d.memories.size} 条偏好记忆", 13, Leaf, true)
            Option("出去串门", Icons.Rounded.Pets) { s.sheet = "意图" }
            Option("投喂近况", Icons.Rounded.Photo, Peach) { s.sheet = "投喂" }
            Option("宠物眼中的我", Icons.Rounded.Face, Mint) { s.open("记忆成长时间轴") }
            Option("社交性格与把关", Icons.Rounded.Tune) { s.open("串门与试聊权限") }
            Option("摸摸", Icons.Rounded.Favorite, Sky) {
                s.stage = listOf("嘿嘿，再摸一下嘛！", "今天也一起去散步吧！", "最喜欢你啦 ♡").random()
                s.sheet = ""
            }
        }
        "投喂" ->
            listOf("相册切片投喂", "兴趣截图投喂", "记笔记").forEach { Option(settingTitle(it)) { s.open(it) } }
        "意图" -> {
            var intent by remember { mutableStateOf("") }
            var selectedPlan by remember { mutableStateOf<String?>(null) }
            Label("这次想聊点什么？", 22, bold = true)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("交换私藏去处", "找同城搭子", "随便认识同频人").forEach { goal ->
                    Action(goal, bg = if (intent == goal) Mint else Color.White) { intent = goal }
                }
            }
            OutlinedTextField(
                intent, { intent = it.take(240) }, Modifier.fillMaxWidth(),
                label = { Text("自定义串门任务") },
                placeholder = { Text("比如周末找人去沙坡尾拍照") },
                maxLines = 3,
            )
            Label("带着行程找搭子（可选）", 16, bold = true)
            Option(if (selectedPlan == null) "✓ 不绑定行程" else "不绑定行程") { selectedPlan = null }
            d.plans.filter { it.status == "待出发" && it.id.isNotBlank() }.forEach { plan ->
                Option("${if (selectedPlan == plan.id) "✓ " else ""}${plan.title} · ${plan.dates}", Icons.Rounded.Map) {
                    selectedPlan = plan.id
                }
            }
            Label("使用旅行偏好和日期重叠匹配，只向对方展示概括的匹配结论。", 12, Gray)
            Action("派${d.pet}出去串门", Modifier.fillMaxWidth()) {
                if (intent.isNotBlank() || selectedPlan != null) s.visit(intent.ifBlank { "找同目的地旅行搭子" }, selectedPlan)
                else s.hint("请选择或填写本次串门任务")
            }
        }
        "串门记录" ->
            s.cloudVisitCards.forEach { card ->
                val status =
                    when (card.status) {
                        "skipped" -> "已略过"
                        "tried" -> "已聊过"
                        else -> "待查看"
                    }
                Option("${card.targetNickname}（${card.targetPetName}）· $status") {
                    s.openVisitTrialChat(card)
                }
            }
        "分享" -> {
            Label("分享笔记或地点", 20, bold = true)
            s.exploreEntries().take(12).forEach { entry ->
                Option("${entry.place} · ${entry.title}", Icons.Rounded.Place) {
                    s.sendCloudMessage(
                        "分享一个好去处：${entry.place} —— ${entry.title}",
                        placeRef = entry.id,
                    )
                    s.sheet = ""
                }
            }
        }
        "更多" -> {
            val conv = s.activeConversation()
            Option("一起拼个出行计划", Icons.Rounded.Map) { s.open("创建计划") }
            Option("分享我的笔记 / 地点", Icons.Rounded.Place, Sky) { s.sheet = "分享" }
            if (conv?.kind == "direct" && !conv.peerUserId.isNullOrBlank()) {
                Option("查看对方公开主页", Icons.Rounded.Person, Mint) {
                    s.sheet = ""
                    s.openPeerProfile(conv.peerUserId)
                }
            }
            if (conv?.kind == "group") {
                Option("管理群聊（成员 / 邀请 / 改群名）", Icons.Rounded.Groups, Peach) { s.sheet = "群聊管理" }
            }
            if (conv != null) {
                Option("清空本会话聊天记录", Icons.Rounded.DeleteOutline, Fog) {
                    s.sheet = ""
                    s.clearChatHistory(conv.id)
                }
            }
        }
        "群聊管理" -> GroupManageMenu(s)
        else -> PlanMenu(s)
    }
}
