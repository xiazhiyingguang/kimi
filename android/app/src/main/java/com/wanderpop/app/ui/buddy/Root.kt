package com.wanderpop.app.ui.buddy

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch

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
        val density = LocalDensity.current
        val imeVisible = WindowInsets.ime.getBottom(density) > 0
        val applyRootImePadding = page != null || !s.signedIn || !s.data.ready
        Box(
            Modifier.fillMaxSize()
                .background(Milk)
                .statusBarsPadding()
                .navigationBarsPadding()
                .then(if (applyRootImePadding) Modifier.imePadding() else Modifier)
        ) {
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
                if (page == null && s.signedIn && s.data.ready && !imeVisible) Dock(s, voice)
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
                14.dp,
                RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
                spotColor = Pine.copy(.16f),
                ambientColor = Pine.copy(.12f),
            )
            .background(Color.White)
            .height(DockHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf("探索", "串门", "聊天", "我的").forEachIndexed { i, label ->
            if (i == 2) {
                Box(
                    Modifier.size(54.dp)
                        .shadow(8.dp, CircleShape, spotColor = Ink.copy(.28f))
                        .background(Ink, CircleShape)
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
                    Icon(Icons.Rounded.Add, "发布", Modifier.size(28.dp), Color.White)
                }
            }
            val active = i == s.tab
            val tint by
                animateColorAsState(
                    if (active) Pine else Color(0xff686b72),
                    animationSpec = tween(200),
                    label = "dockTint$i",
                )
            val pillBg by
                animateColorAsState(
                    if (active) Mint else Color.Transparent,
                    animationSpec = tween(220),
                    label = "dockPillBg$i",
                )
            val pillWidth by
                animateDpAsState(
                    targetValue = if (active) 48.dp else 28.dp,
                    animationSpec =
                        spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium,
                        ),
                    label = "dockPillW$i",
                )
            val liftDp by
                animateDpAsState(
                    targetValue = if (active) (-2).dp else 0.dp,
                    animationSpec =
                        spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    label = "dockLift$i",
                )
            val iconScale = remember { Animatable(1f) }
            val iconRot = remember { Animatable(0f) }
            val animScope = rememberCoroutineScope()

            // 每次切到该 Tab 时触发专属灵动微动效（缩放弹跳 + 指南针旋转 / 爪印摇摆 / 气泡轻弹）
            LaunchedEffect(active) {
                if (active) {
                    launch {
                        iconScale.snapTo(0.82f)
                        iconScale.animateTo(
                            1.14f,
                            spring(dampingRatio = 0.45f, stiffness = 560f),
                        )
                        iconScale.animateTo(
                            1.06f,
                            spring(dampingRatio = 0.65f, stiffness = 360f),
                        )
                    }
                    when (i) {
                        0 -> {
                            iconRot.snapTo(0f)
                            iconRot.animateTo(-22f, tween(110))
                            iconRot.animateTo(12f, tween(120))
                            iconRot.animateTo(0f, spring(dampingRatio = 0.5f, stiffness = 420f))
                        }
                        1 -> {
                            iconRot.snapTo(0f)
                            iconRot.animateTo(-14f, tween(90))
                            iconRot.animateTo(14f, tween(110))
                            iconRot.animateTo(-6f, tween(90))
                            iconRot.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 450f))
                        }
                        else -> iconRot.snapTo(0f)
                    }
                } else {
                    iconScale.animateTo(1f, spring(stiffness = Spring.StiffnessMedium))
                    iconRot.animateTo(0f, tween(150))
                }
            }

            Column(
                Modifier.weight(1f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        if (s.tab == i) {
                            // 重复点击当前 Tab 也有轻微回弹触感
                            animScope.launch {
                                iconScale.animateTo(0.88f, tween(70))
                                iconScale.animateTo(
                                    1.06f,
                                    spring(dampingRatio = 0.45f, stiffness = 500f),
                                )
                            }
                        } else {
                            s.tab = i
                        }
                    }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Box(
                    Modifier.width(pillWidth)
                        .height(30.dp)
                        .offset(y = liftDp)
                        .clip(CircleShape)
                        .background(pillBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        icons[i],
                        null,
                        Modifier.size(22.dp)
                            .graphicsLayer {
                                scaleX = iconScale.value
                                scaleY = iconScale.value
                                rotationZ = iconRot.value
                            },
                        tint,
                    )
                    if (i == 2 && s.totalUnreadCount() > 0)
                        Box(
                            Modifier.align(Alignment.TopEnd)
                                .padding(top = 3.dp, end = 6.dp)
                                .size(8.dp)
                                .background(Red, CircleShape)
                        )
                    if (i == 1 && (s.unseenOrganicVisits > 0 || s.liveEncounter.active))
                        Box(
                            Modifier.align(Alignment.TopEnd)
                                .padding(top = 3.dp, end = 6.dp)
                                .size(8.dp)
                                .background(if (s.unseenOrganicVisits > 0) Red else Pine, CircleShape)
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
            val upcomingPlans = d.plans.filter { it.status == "待出发" && it.id.isNotBlank() }
            val nextCity =
                upcomingPlans.firstOrNull()?.resolvedStops()?.firstOrNull()?.city?.cityName()
                    ?.takeIf { it.isNotBlank() }
                    ?: upcomingPlans.firstOrNull()?.title?.substringBefore(" ·")?.cityName()
                        ?.takeIf { it.isNotBlank() }
                    ?: s.detectedCity.ifBlank { "附近" }
            Label("放 ${d.pet} 去哪儿溜达？", 22, bold = true)
            Label("不用填死板条件，${d.pet}会按你的品味自由聊天，聊得来就多聊，不合拍就礼貌溜走。", 12, Gray)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    "随便逛逛，碰碰运气",
                    "去${nextCity}的小店咖啡馆转转",
                    "找同城慢游搭子",
                ).forEach { goal ->
                    Action(goal, bg = if (intent == goal) Mint else Color.White) { intent = goal }
                }
            }
            OutlinedTextField(
                intent, { intent = it.take(240) }, Modifier.fillMaxWidth(),
                label = { Text("或者随口叮嘱一句（可选）") },
                placeholder = { Text("比如：想找喜欢逛旧书店、拍胶片又不爱早起的朋友") },
                maxLines = 3,
            )
            if (upcomingPlans.isNotEmpty()) {
                Label("顺路带上某趟行程（可选）", 15, bold = true)
                Option(if (selectedPlan == null) "✓ 随便溜达，不限行程" else "随便溜达，不限行程") { selectedPlan = null }
                upcomingPlans.forEach { plan ->
                    Option("${if (selectedPlan == plan.id) "✓ " else ""}${plan.title} · ${plan.dates}", Icons.Rounded.Map) {
                        selectedPlan = plan.id
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Action("后台悄悄溜达", Modifier.weight(1f), Mint) {
                    val finalIntent = intent.ifBlank { "随便逛逛，偶遇同频旅友" }
                    s.visit(finalIntent, selectedPlan, background = true)
                    s.hint("${d.pet}已背上小包去溜达，你可以继续逛，回来会提醒你～")
                }
                Action("现场围观溜达", Modifier.weight(1f), Pine) {
                    val finalIntent = intent.ifBlank { "随便逛逛，偶遇同频旅友" }
                    s.visit(finalIntent, selectedPlan, background = false)
                }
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
