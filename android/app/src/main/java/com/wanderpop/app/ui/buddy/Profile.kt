package com.wanderpop.app.ui.buddy

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.wanderpop.app.R

@Composable
fun Profile(s: Studio) {
    val d = s.data
    val memos = d.memos
    var filter by remember { mutableIntStateOf(0) }
    Column(
        Modifier.fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to Color(0xffdff4ff),
                    0.26f to Milk,
                    1f to Milk,
                )
            )
    ) {
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp, end = 16.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            Tool(Icons.Rounded.Settings, "设置") { s.open("设置") }
        }
        Row(
            Modifier.padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            MyAvatar(82, d.avatarUrl)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val cityLabel =
                    s.detectedCity.ifBlank {
                        s.cloudUsers.firstOrNull { it.id == s.authUserId }?.homeCity?.ifBlank { "西安" }
                            ?: "西安"
                    }
                Label(d.user, 22, bold = true, lines = 1)
                Label("IP：$cityLabel", 12, Leaf, true, lines = 1)
                Label(d.bio.ifBlank { "这个人很懒，还没写个人签名～" }, 13, Gray, lines = 2)
            }
        }
        val counts = listOf(d.plans.size, d.notes.size, memos.size, d.saved.size)
        val statLabels = listOf("计划", "笔记照片", "碎碎念", "收藏")
        val selectedIdx = s.asset.coerceIn(0, 3)

        // 零灰色按压涟漪：丝滑滑动的薄荷青胶囊 + 数字弹跳放大 + 渐变上色动效
        BoxWithConstraints(
            Modifier.fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Fog.copy(.72f))
                .padding(4.dp)
        ) {
            val slotWidth = maxWidth / 4
            val indicatorX by
                animateDpAsState(
                    targetValue = slotWidth * selectedIdx,
                    animationSpec =
                        spring(
                            dampingRatio = 0.72f,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    label = "profileStatSlide",
                )
            // 滑动白底薄荷高光胶囊
            Box(
                Modifier.offset(x = indicatorX)
                    .width(slotWidth)
                    .height(58.dp)
                    .shadow(3.dp, RoundedCornerShape(16.dp), ambientColor = Pine.copy(.14f), spotColor = Pine.copy(.14f))
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White)
                    .border(1.dp, Lime.copy(.85f), RoundedCornerShape(16.dp))
            )
            Row(Modifier.fillMaxWidth()) {
                statLabels.forEachIndexed { i, title ->
                    val isSelected = i == selectedIdx
                    val numScale by
                        animateFloatAsState(
                            targetValue = if (isSelected) 1.12f else 0.96f,
                            animationSpec =
                                spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMedium,
                                ),
                            label = "statNumScale$i",
                        )
                    val numLift by
                        animateDpAsState(
                            targetValue = if (isSelected) (-1.5).dp else 0.dp,
                            animationSpec =
                                spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMedium,
                                ),
                            label = "statNumLift$i",
                        )
                    val numColor by
                        animateColorAsState(
                            if (isSelected) Pine else Ink.copy(.78f),
                            tween(200),
                            label = "statNumColor$i",
                        )
                    val labelColor by
                        animateColorAsState(
                            if (isSelected) Leaf else Gray,
                            tween(200),
                            label = "statLabelColor$i",
                        )
                    Column(
                        Modifier.weight(1f)
                            .height(58.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                s.asset = i
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            Modifier.offset(y = numLift)
                                .graphicsLayer {
                                    scaleX = numScale
                                    scaleY = numScale
                                }
                        ) {
                            Label(counts[i].toString(), 20, numColor, bold = true)
                        }
                        Spacer(Modifier.height(1.dp))
                        Label(title, 11, labelColor, bold = isSelected, lines = 1)
                    }
                }
            }
        }

        // 下方精简滑动荧光指示条（零硬切，与上方胶囊同频联动）
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            val tabW = maxWidth / 4
            val barW = 28.dp
            val barX by
                animateDpAsState(
                    targetValue = tabW * selectedIdx + (tabW - barW) / 2,
                    animationSpec =
                        spring(
                            dampingRatio = 0.72f,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    label = "profileUnderlineX",
                )
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth()) {
                    listOf("我的计划", "笔记与照片", "碎碎念", "收藏").forEachIndexed { i, t ->
                        val isSelected = i == selectedIdx
                        val textColor by
                            animateColorAsState(
                                if (isSelected) Pine else Gray,
                                tween(180),
                                label = "tabTextColor$i",
                            )
                        val textScale by
                            animateFloatAsState(
                                if (isSelected) 1.04f else 1f,
                                spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                                label = "tabTextScale$i",
                            )
                        Box(
                            Modifier.weight(1f)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {
                                    s.asset = i
                                }
                                .padding(top = 4.dp, bottom = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier.graphicsLayer {
                                    scaleX = textScale
                                    scaleY = textScale
                                }
                            ) {
                                Label(t, 13, textColor, bold = isSelected, lines = 1)
                            }
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().height(3.5.dp)) {
                    Box(
                        Modifier.offset(x = barX)
                            .width(barW)
                            .height(3.5.dp)
                            .clip(CircleShape)
                            .background(Pine)
                    )
                }
            }
        }
        HorizontalDivider(color = Hairline)
        AnimatedContent(
            targetState = selectedIdx,
            transitionSpec = {
                val forward = targetState > initialState
                (slideInHorizontally(tween(220)) { if (forward) it / 8 else -it / 8 } +
                    fadeIn(tween(200)))
                    .togetherWith(
                        slideOutHorizontally(tween(180)) { if (forward) -it / 10 else it / 10 } +
                            fadeOut(tween(160))
                    )
            },
            label = "profileAssetContent",
        ) { activeAsset ->
        when (activeAsset) {
            0 -> {
                var showImportCode by remember { mutableStateOf(false) }
                var checklistPlanId by remember { mutableStateOf<String?>(null) }
                var budgetPlanId by remember { mutableStateOf<String?>(null) }
                var sharePlanId by remember { mutableStateOf<String?>(null) }

                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    item(key = "create_plan_cta") {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Action(
                                "＋ 新建出行计划",
                                Modifier.weight(1.35f),
                                Pine,
                            ) {
                                s.draftStop = null
                                s.draftEntry = null
                                s.draftCity = s.detectedCity.ifBlank { "西安" }
                                s.open("创建计划")
                            }
                            Action(
                                "使用口令",
                                Modifier.weight(0.85f),
                                Mint,
                            ) {
                                showImportCode = true
                            }
                        }
                    }
                    if (d.plans.isEmpty()) {
                        item {
                            Label("还没有出行计划，点击上方按钮 30 秒生成专属路线～", 14, Gray)
                        }
                    }
                    itemsIndexed(d.plans, key = { idx, p -> p.id.ifBlank { "plan_$idx" } }) { i, plan ->
                        var confirmDel by remember(plan.id) { mutableStateOf(false) }
                        val stops = plan.resolvedStops()
                        val emptyDays = remember(plan) { plan.emptyDayNumbers() }
                        val countdown = remember(plan) { plan.countdownBadge() }
                        val totalDays = plan.days.coerceAtLeast(1)
                        val nights = (totalDays - 1).coerceAtLeast(0)
                        val totalBooked = remember(stops) { stops.count { it.booked } }
                        val rawCover = plan.coverKey.ifBlank { stops.firstOrNull()?.coverKey ?: "art_xian" }
                        val coverRes =
                            when {
                                plan.title == "西安 · 追着晚霞逛长安" -> R.drawable.xian_sunset
                                plan.title.contains("西安") && rawCover == "art_coast" -> R.drawable.xian_sunset
                                else -> drawableForKey(rawCover)
                            }
                        Column(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color.White)
                                .border(1.dp, Hairline, RoundedCornerShape(20.dp))
                                .clickable {
                                    s.plan = i
                                    s.open("行程详情")
                                }
                        ) {
                            Box(Modifier.fillMaxWidth().height(168.dp)) {
                                Photo(coverRes, Modifier.fillMaxSize())
                                Column(
                                    Modifier.fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(Color.Transparent, Ink.copy(.82f))
                                            )
                                        )
                                        .padding(16.dp)
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            if (countdown != null) {
                                                Tag(countdown, Color.White.copy(.94f), Pine)
                                            } else {
                                                Tag(
                                                    plan.status,
                                                    if (plan.status == "已完成") Fog else Lime,
                                                    Ink,
                                                )
                                            }
                                            Tag("${totalDays}天${nights}晚", Color.White.copy(.9f), Ink)
                                        }
                                        Box(
                                            Modifier.size(34.dp)
                                                .clip(CircleShape)
                                                .background(Ink.copy(.48f))
                                                .clickable { confirmDel = true },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                "删除计划",
                                                Modifier.size(18.dp),
                                                Color.White,
                                            )
                                        }
                                    }
                                    Spacer(Modifier.weight(1f))
                                    Label(plan.title, 20, Color.White, true, lines = 1)
                                    val meta =
                                        buildString {
                                            append("${plan.dates}  ·  ${stops.size} 个地点")
                                            if (totalBooked > 0) append("  ·  已约 $totalBooked 站")
                                        }
                                    Label(meta, 12, Color.White.copy(.92f), lines = 1)
                                }
                            }
                            // Quick tools bar on every Plan card (exact Screenshot 1: 行李清单 + 账本 + 口令分享!)
                            val checklist = remember(plan) { plan.resolvedChecklist() }
                            val doneChk = checklist.count { it.checked }
                            val planTotalCost = remember(stops) { stops.sumOf { it.costCny } }
                            Row(
                                Modifier.fillMaxWidth()
                                    .background(Color.White)
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    Modifier.clip(CircleShape)
                                        .background(Wash)
                                        .clickable { checklistPlanId = plan.id }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(Icons.Rounded.Luggage, null, Modifier.size(14.dp), Pine)
                                    Label("行李清单 $doneChk/${checklist.size}", 12, Ink, true)
                                }
                                Row(
                                    Modifier.clip(CircleShape)
                                        .background(Wash)
                                        .clickable { budgetPlanId = plan.id }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(Icons.Rounded.AccountBalanceWallet, null, Modifier.size(14.dp), Pine)
                                    Label(if (planTotalCost > 0) "账本 ¥$planTotalCost" else "账本", 12, Ink, true)
                                }
                                Spacer(Modifier.weight(1f))
                                Row(
                                    Modifier.clip(CircleShape)
                                        .background(Mint)
                                        .clickable { sharePlanId = plan.id }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Icon(Icons.Rounded.Share, null, Modifier.size(13.dp), Pine)
                                    Label("口令", 12, Pine, true)
                                }
                            }
                            if (emptyDays.isNotEmpty()) {
                                val emptyLabel =
                                    emptyDays.take(3).joinToString("、") { "第 $it 天" } +
                                        if (emptyDays.size > 3) " 等 ${emptyDays.size} 天" else ""
                                Row(
                                    Modifier.fillMaxWidth()
                                        .background(Wash.copy(.75f))
                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(Icons.Rounded.CalendarToday, null, Modifier.size(16.dp), Pine)
                                    Label(
                                        "${emptyLabel}还没有安排，点此去添加地点",
                                        12,
                                        Ink,
                                        true,
                                        Modifier.weight(1f),
                                        1,
                                    )
                                    Icon(Icons.Rounded.ChevronRight, null, Modifier.size(16.dp), Gray)
                                }
                            }
                        }
                        if (confirmDel) {
                            AlertDialog(
                                onDismissRequest = { confirmDel = false },
                                title = { Text("删除行程计划？") },
                                text = { Text("将删除「${plan.title}」并同步从云端移除。") },
                                confirmButton = {
                                    TextButton({
                                        confirmDel = false
                                        s.deletePlan(plan)
                                    }) { Text("删除", color = Red) }
                                },
                                dismissButton = {
                                    TextButton({ confirmDel = false }) { Text("取消") }
                                },
                            )
                        }
                    }
                }
                if (showImportCode) {
                    ImportPlanCodeDialog(
                        onDismiss = { showImportCode = false },
                        onImportPlan = { imported ->
                            s.savePlanToCloud(imported)
                            val newIdx = s.data.plans.indexOfFirst { it.id == imported.id }
                            if (newIdx >= 0) s.plan = newIdx
                            s.hint("已通过口令导入「${imported.title}」")
                            s.open("行程详情")
                        },
                    )
                }
                checklistPlanId?.let { pid ->
                    val targetPlan = d.plans.firstOrNull { it.id == pid }
                    if (targetPlan != null) {
                        PackingChecklistSheet(
                            plan = targetPlan,
                            onDismiss = { checklistPlanId = null },
                            onUpdateChecklist = { nextList ->
                                s.savePlanToCloud(targetPlan.withChecklist(nextList))
                            },
                        )
                    } else checklistPlanId = null
                }
                budgetPlanId?.let { pid ->
                    val targetIdx = d.plans.indexOfFirst { it.id == pid }
                    val targetPlan = d.plans.getOrNull(targetIdx)
                    if (targetPlan != null) {
                        TripBudgetSheet(
                            plan = targetPlan,
                            onDismiss = { budgetPlanId = null },
                            onEditStopCost = { _, _ ->
                                budgetPlanId = null
                                s.plan = targetIdx
                                s.open("行程详情")
                            },
                        )
                    } else budgetPlanId = null
                }
                sharePlanId?.let { pid ->
                    val targetPlan = d.plans.firstOrNull { it.id == pid }
                    if (targetPlan != null) {
                        SharePlanCodeDialog(
                            plan = targetPlan,
                            onDismiss = { sharePlanId = null },
                            onCopied = { s.hint("已复制「${targetPlan.title}」行程口令") },
                        )
                    } else sharePlanId = null
                }
            }
            1 -> {
                Box(Modifier.padding(start = 14.dp)) {
                    Choices(listOf("全部", "已公开到探索", "仅自己可见"), filter) { filter = it }
                }
                Wall(s, d.notes.filter { filter == 0 || it.public == (filter == 1) }, mine = true)
            }
            2 ->
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    itemsIndexed(memos) { i, m -> MemoCard(s, i, m) }
                }
            else -> Wall(s, s.allKnownEntries().filter { it.id in d.saved || it.place in d.saved })
        }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MemoCard(s: Studio, i: Int, m: Memo) {
    var menu by remember(m) { mutableStateOf(false) }
    Panel(Modifier.combinedClickable(onClick = {}, onLongClick = { menu = true })) {
        Label("●  " + m.time, 13, Leaf, true)
        if (!m.typed) Playback(m.audio, m.text)
        Label(m.text, 16)
        val keyword =
            listOf("日落", "咖啡", "下雨", "海边", "拍照", "散步", "周末").firstOrNull { it in m.text } ?: "日常"
        val mood =
            when {
                "开心" in m.text -> "愉快"
                "累" in m.text -> "疲惫"
                "想" in m.text -> "期待"
                else -> "记录"
            }
        Tag(
            if (m.synced) "$mood · $keyword    已同步给${s.data.pet}" else "仅自己可见",
            if (m.synced) Mint else Fog,
        )
        DropdownMenu(menu, { menu = false }) {
            listOf("从宠物记忆剔除", "删除碎碎念").forEachIndexed { n, t ->
                DropdownMenuItem(
                    { Text(t) },
                    {
                        menu = false
                        if (n == 0) s.unSyncMemo(i) else s.deleteMemo(i)
                    },
                )
            }
        }
    }
}

@Composable
fun SwitchRow(title: String, value: Boolean, update: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label(title, 15, modifier = Modifier.weight(1f))
        Switch(value, update)
    }
}

@Composable
fun Rhythm(
    s: Studio,
    keys: List<String> = listOf("慢逛                         打卡", "热闹                         清静"),
) {
    keys.forEach { name ->
        var value by remember { mutableFloatStateOf(s.data.prefs[name] ?: .35f) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Label(name.substringBefore(' '), bold = true)
            Label(
                if (name == "同城范围") "${1+(value*49).toInt()} km" else name.substringAfterLast(' '),
                color = Leaf,
                bold = true,
            )
        }
        Slider(
            value,
            { value = it },
            modifier = Modifier.fillMaxWidth(),
            colors =
                SliderDefaults.colors(
                    thumbColor = Leaf,
                    activeTrackColor = Leaf,
                    inactiveTrackColor = Fog,
                ),
            onValueChangeFinished = { s.updatePref(name, value) },
        )
    }
}

@Composable
private fun RiskBubbles(s: Studio) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        risks.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { risk ->
                    val checked = s.flag(risk)
                    Row(
                        Modifier.weight(1f)
                            .heightIn(min = 54.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (checked) Mint else Fog)
                            .toggleable(checked, role = Role.Checkbox) { s.toggle(risk, it) }
                            .padding(horizontal = 11.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            if (checked) Icons.Rounded.CheckCircle else Icons.Rounded.Add,
                            null,
                            Modifier.size(18.dp),
                            if (checked) Leaf else Gray,
                        )
                        Label(risk, 13, if (checked) Leaf else Ink, checked, Modifier.weight(1f))
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun Welcome(s: Studio) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val d = s.data
    var pet by rememberSaveable { mutableStateOf(d.pet) }
    var place by rememberSaveable { mutableStateOf("") }
    fun done() {
        val nextPet = pet.trim().ifBlank { "青团" }
        s.save(s.data.copy(ready = true))
        s.updateProfile(s.data.user, s.data.bio, nextPet)
        if (place.isNotBlank()) s.addMemory("喜欢的去处 · ${place.trim()}", "onboarding")
    }
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            repeat(4) {
                Spacer(
                    Modifier.padding(end = 5.dp)
                        .size(if (it == step) 25.dp else 7.dp, 7.dp)
                        .background(if (it == step) Ink else Color.LightGray, CircleShape)
                )
            }
            Spacer(Modifier.weight(1f))
            TextButton(::done) { Text("跳过") }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            Label(listOf("你好，旅行搭子！", "你喜欢怎样旅行？", "哪些事最扫兴？", "分享一点日常")[step], 29, bold = true)
            Label(listOf("给新朋友取个名字吧", "让它跟上你的步调", "选出旅行时要避开的事", "一张生活照，或一个喜欢的去处")[step], 15, Gray)
            Mascot(Modifier.fillMaxWidth().height(if (step == 0) 300.dp else 145.dp)) {
                s.hint("很高兴认识你！")
            }
            when (step) {
                0 ->
                    TextField(
                        pet,
                        { pet = it.take(10) },
                        Modifier.fillMaxWidth(),
                        label = { Text("宠物名字") },
                        singleLine = true,
                        shape = Round,
                        colors =
                            TextFieldDefaults.colors(
                                focusedContainerColor = Fog,
                                unfocusedContainerColor = Fog,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                    )
                1 -> Panel { Rhythm(s) }
                2 -> RiskBubbles(s)
                else -> {
                    Field("喜欢的去处", place) { place = it }
                    ImageFeed(s)
                }
            }
        }
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (step > 0) Action("上一步", bg = Fog) { step-- }
            Action(if (step == 3) "开始探索" else "继续  →", Modifier.weight(1f), Ink) {
                if (step == 3) done() else step++
            }
        }
    }
}
