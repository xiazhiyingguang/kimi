package com.wanderpop.app.feature.trip

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tencent.tencentmap.mapsdk.maps.model.LatLng
import com.wanderpop.app.core.map.TencentMapComposeView
import com.wanderpop.app.core.map.MapPinItem
import com.wanderpop.app.data.model.CandidatePoiUiModel
import com.wanderpop.app.data.model.ChecklistItemUiModel
import com.wanderpop.app.data.model.EventType
import com.wanderpop.app.data.model.RouteSegmentInfo
import com.wanderpop.app.data.model.SettlementTransfer
import com.wanderpop.app.data.model.TripCommentUiModel
import com.wanderpop.app.data.model.TripEventUiModel
import com.wanderpop.app.data.model.TripExpenseUiModel
import com.wanderpop.app.data.model.TripMember
import com.wanderpop.app.data.model.VoteType
import com.wanderpop.app.data.repo.WanderPopRepository
import com.wanderpop.app.ui.components.SoftAvatar
import com.wanderpop.app.ui.components.SoftCard
import com.wanderpop.app.ui.components.SoftFilterChip
import com.wanderpop.app.ui.components.SoftInputField
import com.wanderpop.app.ui.components.SoftPillButton
import com.wanderpop.app.ui.components.SoftSegmentedControl
import com.wanderpop.app.ui.components.TonalBadge
import com.wanderpop.app.ui.components.memberAvatarTint
import com.wanderpop.app.ui.components.visualStyle
import com.wanderpop.app.ui.theme.AmberAccent
import com.wanderpop.app.ui.theme.AmberSoft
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
import kotlinx.coroutines.launch

@Composable
fun TripRoomScreen(
    tripId: String,
    repo: WanderPopRepository,
    onBack: () -> Unit
) {
    val trip by repo.observeTrip(tripId).collectAsState(initial = null)
    val allEvents by repo.observeEvents(tripId).collectAsState(initial = emptyList())
    val candidates by repo.observeCandidates(tripId).collectAsState(initial = emptyList())
    val comments by repo.observeComments(tripId).collectAsState(initial = emptyList())
    val checklist by repo.observeChecklist(tripId).collectAsState(initial = emptyList())
    val expenses by repo.observeExpenses(tripId).collectAsState(initial = emptyList())

    val scope = rememberCoroutineScope()
    var selectedDay by remember { mutableIntStateOf(1) }
    var activeRoomTab by remember { mutableIntStateOf(0) } // 0=日程, 1=投票, 2=清单, 3=记账
    var selectedEventId by remember { mutableStateOf<String?>(null) }

    var showAddEventDialog by remember { mutableStateOf(false) }
    var editingEvent by remember { mutableStateOf<TripEventUiModel?>(null) }
    var showProposeDialog by remember { mutableStateOf(false) }
    var showAddCheckDialog by remember { mutableStateOf(false) }
    var showTemplateDialog by remember { mutableStateOf(false) }
    var showAddExpenseDialog by remember { mutableStateOf(false) }
    var showInviteDialog by remember { mutableStateOf(false) }

    val dayEvents = remember(allEvents, selectedDay) {
        allEvents.filter { it.dayIndex == selectedDay }.sortedBy { it.orderIndex }
    }

    val routeSegments = remember { mutableStateMapOf<String, RouteSegmentInfo>() }
    LaunchedEffect(dayEvents) {
        routeSegments.clear()
        for (i in 0 until dayEvents.size - 1) {
            val from = dayEvents[i]
            val to = dayEvents[i + 1]
            routeSegments["${from.id}_${to.id}"] = repo.getOrComputeRoute(from, to)
        }
    }

    val currentTrip = trip ?: return

    Column(modifier = Modifier.fillMaxSize().background(CanvasPorcelain).imePadding()) {
        // 上半屏：真实腾讯 3D 地图 + 悬浮返回/成员/分享顶栏
        Box(modifier = Modifier.fillMaxWidth().height(260.dp)) {
            val dayPins = remember(dayEvents) {
                dayEvents.mapIndexed { idx, ev ->
                    MapPinItem(
                        id = ev.id,
                        title = ev.title,
                        subtitle = "${ev.startTime} · ${ev.eventType.label}",
                        lat = ev.lat,
                        lng = ev.lng,
                        badgeNumber = idx + 1
                    )
                }
            }
            TencentMapComposeView(
                pins = dayPins,
                selectedPinId = selectedEventId,
                onPinSelected = { id -> selectedEventId = id },
                drawRoutePolyline = true,
                defaultCenter = dayEvents.firstOrNull()?.let { LatLng(it.lat, it.lng) } ?: LatLng(25.7145, 100.1932),
                defaultZoom = 12.5f
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = SurfaceWhite.copy(alpha = 0.94f),
                    shadowElevation = 4.dp,
                    border = BorderStroke(0.8.dp, HairlineBorder)
                ) {
                    Box(modifier = Modifier.size(38.dp).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = InkPrimary, modifier = Modifier.size(19.dp))
                    }
                }

                Spacer(Modifier.width(10.dp))

                // 点击顶部房间胶囊可打开队友管理与邀请
                Surface(
                    modifier = Modifier.weight(1f).clickable { showInviteDialog = true },
                    shape = RoundedCornerShape(999.dp),
                    color = SurfaceWhite.copy(alpha = 0.94f),
                    shadowElevation = 4.dp,
                    border = BorderStroke(0.8.dp, HairlineBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(currentTrip.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${currentTrip.cityName} · Day $selectedDay · ${currentTrip.members.size}位搭子", fontSize = 10.sp, color = InkSecondary)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                            currentTrip.members.take(3).forEachIndexed { idx, m ->
                                SoftAvatar(name = m.name, tintColor = memberAvatarTint(idx), size = 24.dp, online = m.isOnline)
                            }
                        }
                    }
                }

                Spacer(Modifier.width(10.dp))

                Surface(
                    shape = CircleShape,
                    color = SurfaceWhite.copy(alpha = 0.94f),
                    shadowElevation = 4.dp,
                    border = BorderStroke(0.8.dp, HairlineBorder)
                ) {
                    Box(modifier = Modifier.size(38.dp).clickable { showInviteDialog = true }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Share, contentDescription = "邀请与分享", tint = InkPrimary, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // 下半屏：4 栏协作抽屉面板
        Surface(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = CanvasPorcelain,
            shadowElevation = 10.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                    Box(modifier = Modifier.width(36.dp).height(4.dp).clip(RoundedCornerShape(99.dp)).background(HairlineBorder))
                }

                SoftSegmentedControl(
                    tabs = listOf("日程", "投票", "清单", "记账"),
                    selectedIndex = activeRoomTab,
                    onSelect = { activeRoomTab = it },
                    modifier = Modifier.padding(horizontal = 16.dp)
                )

                Spacer(Modifier.height(12.dp))

                when (activeRoomTab) {
                    0 -> CleanTimelineTab(
                        daysCount = currentTrip.daysCount,
                        selectedDay = selectedDay,
                        onSelectDay = { selectedDay = it },
                        onAddDay = {
                            scope.launch {
                                repo.addDayToTrip(tripId)
                                selectedDay = (currentTrip.daysCount + 1).coerceAtMost(14)
                            }
                        },
                        dayEvents = dayEvents,
                        selectedEventId = selectedEventId,
                        routeSegments = routeSegments,
                        comments = comments,
                        onSelectEvent = { selectedEventId = it.id },
                        onEditEvent = { editingEvent = it },
                        onMoveUp = { ev -> scope.launch { repo.moveEventUpOrDown(tripId, selectedDay, ev.id, true) } },
                        onMoveDown = { ev -> scope.launch { repo.moveEventUpOrDown(tripId, selectedDay, ev.id, false) } },
                        onDelete = { ev -> scope.launch { repo.deleteEvent(ev.id) } },
                        onAddEventClick = { showAddEventDialog = true },
                        onSendComment = { text -> scope.launch { repo.addComment(tripId, selectedEventId, text) } }
                    )

                    1 -> CleanVotingPoolTab(
                        candidates = candidates,
                        selectedDay = selectedDay,
                        onVote = { c, v -> scope.launch { repo.voteCandidate(c, v) } },
                        onPromote = { c -> scope.launch { repo.promoteCandidateToDay(c, selectedDay) } },
                        onProposeClick = { showProposeDialog = true }
                    )

                    2 -> CleanChecklistTab(
                        items = checklist,
                        onToggle = { item -> scope.launch { repo.toggleChecklist(item) } },
                        onDelete = { item -> scope.launch { repo.deleteChecklistItem(item.id) } },
                        onCycleAssignee = { item -> scope.launch { repo.cycleChecklistAssignee(item, currentTrip.members) } },
                        onAddClick = { showAddCheckDialog = true },
                        onImportTemplateClick = { showTemplateDialog = true }
                    )

                    else -> CleanLedgerTab(
                        expenses = expenses,
                        settlements = remember(expenses) { repo.computeAaSettlements(expenses) },
                        onAddExpenseClick = { showAddExpenseDialog = true },
                        onDeleteExpense = { id -> scope.launch { repo.deleteExpense(id) } }
                    )
                }
            }
        }
    }

    // 弹窗：添加节点
    if (showAddEventDialog) {
        var title by remember { mutableStateOf("") }
        var time by remember { mutableStateOf("14:30") }
        var note by remember { mutableStateOf("") }
        var chosenType by remember { mutableStateOf(EventType.PLAY) }
        val quickTypes = listOf(EventType.PLAY, EventType.RESTAURANT, EventType.HOTEL, EventType.TRAIN, EventType.BICYCLE, EventType.WALKING)
        AlertDialog(
            onDismissRequest = { showAddEventDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("添加 Day $selectedDay 行程点", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = InkPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(quickTypes) { t ->
                            val (icon, _, _) = t.visualStyle()
                            SoftFilterChip(t.label, chosenType == t, { chosenType = t }, icon = icon, unselectedBg = SurfaceSubtle)
                        }
                    }
                    SoftInputField(title, { title = it }, "地点或事项名称")
                    SoftInputField(time, { time = it }, "时间（如 14:30）")
                    SoftInputField(note, { note = it }, "备注或攻略（选填）")
                }
            },
            confirmButton = {
                SoftPillButton("加入日程", height = 38.dp, onClick = {
                    if (title.isNotBlank()) {
                        showAddEventDialog = false
                        val baseLat = dayEvents.lastOrNull()?.lat ?: 25.70
                        val baseLng = dayEvents.lastOrNull()?.lng ?: 100.18
                        scope.launch {
                            repo.addEvent(tripId, selectedDay, title.trim(), chosenType, time.ifBlank { "15:00" }, note.trim(),
                                baseLat + ((-25..25).random() / 1000.0), baseLng + ((-25..25).random() / 1000.0))
                        }
                    }
                })
            },
            dismissButton = { TextButton(onClick = { showAddEventDialog = false }) { Text("取消", color = InkSecondary) } }
        )
    }

    // 弹窗：编辑节点（支持修改标题/时间/类型/跨天移动）
    editingEvent?.let { ev ->
        var title by remember(ev.id) { mutableStateOf(ev.title) }
        var time by remember(ev.id) { mutableStateOf(ev.startTime) }
        var note by remember(ev.id) { mutableStateOf(ev.note) }
        var chosenType by remember(ev.id) { mutableStateOf(ev.eventType) }
        var targetDay by remember(ev.id) { mutableIntStateOf(ev.dayIndex) }
        val quickTypes = listOf(EventType.PLAY, EventType.RESTAURANT, EventType.HOTEL, EventType.TRAIN, EventType.BICYCLE, EventType.WALKING)

        AlertDialog(
            onDismissRequest = { editingEvent = null },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("编辑行程节点", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = InkPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("移动到第几天", fontSize = 12.sp, color = InkSecondary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items((1..currentTrip.daysCount).toList()) { d ->
                            SoftFilterChip("Day $d", targetDay == d, { targetDay = d }, unselectedBg = SurfaceSubtle)
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(quickTypes) { t ->
                            val (icon, _, _) = t.visualStyle()
                            SoftFilterChip(t.label, chosenType == t, { chosenType = t }, icon = icon, unselectedBg = SurfaceSubtle)
                        }
                    }
                    SoftInputField(title, { title = it }, "节点名称")
                    SoftInputField(time, { time = it }, "时间")
                    SoftInputField(note, { note = it }, "备注", singleLine = false, minLines = 2)
                }
            },
            confirmButton = {
                SoftPillButton("保存修改", height = 38.dp, onClick = {
                    scope.launch {
                        repo.updateEvent(ev, title, chosenType, targetDay, time, note)
                        selectedDay = targetDay
                    }
                    editingEvent = null
                })
            },
            dismissButton = { TextButton(onClick = { editingEvent = null }) { Text("取消", color = InkSecondary) } }
        )
    }

    // 弹窗：提议候选景点
    if (showProposeDialog) {
        var name by remember { mutableStateOf("") }
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showProposeDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("提议新地点", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = InkPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoftInputField(name, { name = it }, "想去的景点或餐厅名称")
                    SoftInputField(reason, { reason = it }, "推荐理由（方便队友投票）", singleLine = false, minLines = 2)
                }
            },
            confirmButton = {
                SoftPillButton("发起投票", height = 38.dp, onClick = {
                    if (name.isNotBlank()) {
                        showProposeDialog = false
                        scope.launch { repo.proposeCandidate(tripId, name.trim(), EventType.PLAY, reason.trim()) }
                    }
                })
            },
            dismissButton = { TextButton(onClick = { showProposeDialog = false }) { Text("取消", color = InkSecondary) } }
        )
    }

    // 弹窗：新增清单项
    if (showAddCheckDialog) {
        var title by remember { mutableStateOf("") }
        var category by remember { mutableStateOf("公共物资") }
        AlertDialog(
            onDismissRequest = { showAddCheckDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("新增分工物品", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = InkPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoftInputField(category, { category = it }, "物品分类")
                    SoftInputField(title, { title = it }, "物品名称（如：三脚架）")
                }
            },
            confirmButton = {
                SoftPillButton("添加", height = 38.dp, onClick = {
                    if (title.isNotBlank()) {
                        showAddCheckDialog = false
                        scope.launch { repo.addChecklistItem(tripId, category.ifBlank { "其他" }, title.trim(), currentTrip.members.first()) }
                    }
                })
            },
            dismissButton = { TextButton(onClick = { showAddCheckDialog = false }) { Text("取消", color = InkSecondary) } }
        )
    }

    // 弹窗：导入清单模板
    if (showTemplateDialog) {
        val templates = listOf("通用出行", "海岛防晒", "高原保暖", "出境必备")
        AlertDialog(
            onDismissRequest = { showTemplateDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("一键导入出行清单模板", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = InkPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    templates.forEach { tpl ->
                        SoftCard(
                            modifier = Modifier.fillMaxWidth(),
                            elevation = 0.dp,
                            backgroundColor = SurfaceSubtle,
                            onClick = {
                                showTemplateDialog = false
                                scope.launch { repo.importChecklistTemplate(tripId, tpl, currentTrip.members.first()) }
                            },
                            contentPadding = PaddingValues(12.dp)
                        ) {
                            Text("导入「$tpl」必备清单", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showTemplateDialog = false }) { Text("关闭", color = InkSecondary) } }
        )
    }

    // 弹窗：记一笔多币种 AA 账单
    if (showAddExpenseDialog) {
        var title by remember { mutableStateOf("") }
        var amountStr by remember { mutableStateOf("") }
        var currency by remember { mutableStateOf("CNY") }
        var category by remember { mutableStateOf("餐饮") }
        var payer by remember { mutableStateOf(currentTrip.members.firstOrNull()?.name ?: "我") }
        val currencies = listOf("CNY", "JPY", "USD", "EUR", "HKD", "THB")
        val categories = listOf("餐饮", "住宿", "交通", "门票", "购物")

        AlertDialog(
            onDismissRequest = { showAddExpenseDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("记一笔旅途 AA 消费", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = InkPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoftInputField(title, { title = it }, "消费项目（如：晚餐火锅）")
                    SoftInputField(amountStr, { amountStr = it.filter { c -> c.isDigit() || c == '.' } }, "金额（如 320）")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(currencies) { cur ->
                            SoftFilterChip(cur, currency == cur, { currency = cur }, unselectedBg = SurfaceSubtle)
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(categories) { cat ->
                            SoftFilterChip(cat, category == cat, { category = cat }, unselectedBg = SurfaceSubtle)
                        }
                    }
                    Text("谁付的款：", fontSize = 12.sp, color = InkSecondary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(currentTrip.members) { m ->
                            SoftFilterChip(m.name, payer == m.name, { payer = m.name }, unselectedBg = SurfaceSubtle)
                        }
                    }
                }
            },
            confirmButton = {
                SoftPillButton("保存并自动 AA", height = 38.dp, onClick = {
                    val amt = amountStr.toDoubleOrNull()
                    if (title.isNotBlank() && amt != null && amt > 0) {
                        showAddExpenseDialog = false
                        scope.launch {
                            repo.addExpense(
                                tripId = tripId,
                                title = title,
                                category = category,
                                amount = amt,
                                currency = currency,
                                payerName = payer,
                                participants = currentTrip.members.map { it.name }
                            )
                        }
                    }
                })
            },
            dismissButton = { TextButton(onClick = { showAddExpenseDialog = false }) { Text("取消", color = InkSecondary) } }
        )
    }

    // 弹窗：队友管理、添加队友与广场发布
    if (showInviteDialog) {
        var newMate by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showInviteDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("行程房成员与分享", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = InkPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(SurfaceSubtle).padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("6 位房间邀请口令", fontSize = 11.sp, color = InkSecondary)
                            Text(currentTrip.inviteCode, fontSize = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp, color = InkPrimary)
                        }
                    }

                    Text("当前房间搭子 (${currentTrip.members.size})", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = InkSecondary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(currentTrip.members) { idx, m ->
                            Row(
                                modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(SurfaceSubtle).padding(start = 4.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SoftAvatar(m.name, memberAvatarTint(idx), size = 22.dp, online = m.isOnline)
                                Spacer(Modifier.width(5.dp))
                                Text(m.name, fontSize = 12.sp, color = InkPrimary)
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SoftInputField(newMate, { newMate = it }, "直接拉一位好友昵称进房", modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(6.dp))
                        SoftPillButton("添加", height = 38.dp, onClick = {
                            if (newMate.isNotBlank()) {
                                scope.launch { repo.addTeammateToTrip(tripId, newMate) }
                                newMate = ""
                            }
                        })
                    }

                    SoftPillButton(
                        text = if (currentTrip.isPublic) "已公开到地图广场（点击设为私密）" else "发布到地图广场供他人抄作业",
                        icon = Icons.Rounded.Public,
                        containerColor = if (currentTrip.isPublic) MintSoft else CoralPrimary,
                        contentColor = if (currentTrip.isPublic) MintAccent else SurfaceWhite,
                        onClick = { scope.launch { repo.togglePublic(tripId, currentTrip.isPublic) } },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showInviteDialog = false }) { Text("完成", color = InkPrimary, fontWeight = FontWeight.SemiBold) } }
        )
    }
}

@Composable
private fun CleanTimelineTab(
    daysCount: Int,
    selectedDay: Int,
    onSelectDay: (Int) -> Unit,
    onAddDay: () -> Unit,
    dayEvents: List<TripEventUiModel>,
    selectedEventId: String?,
    routeSegments: Map<String, RouteSegmentInfo>,
    comments: List<TripCommentUiModel>,
    onSelectEvent: (TripEventUiModel) -> Unit,
    onEditEvent: (TripEventUiModel) -> Unit,
    onMoveUp: (TripEventUiModel) -> Unit,
    onMoveDown: (TripEventUiModel) -> Unit,
    onDelete: (TripEventUiModel) -> Unit,
    onAddEventClick: () -> Unit,
    onSendComment: (String) -> Unit
) {
    var draftComment by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            LazyRow(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items((1..daysCount).toList()) { day ->
                    SoftFilterChip("Day $day", selectedDay == day, { onSelectDay(day) })
                }
                item {
                    SoftFilterChip("+ 加一天", false, onAddDay, unselectedBg = SurfaceSubtle)
                }
            }
            Spacer(Modifier.width(8.dp))
            SoftPillButton("添加", icon = Icons.Rounded.Add, height = 34.dp, onClick = onAddEventClick)
        }

        Spacer(Modifier.height(10.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (dayEvents.isEmpty()) {
                item {
                    SoftCard(modifier = Modifier.fillMaxWidth(), elevation = 0.dp, backgroundColor = SurfaceSubtle) {
                        Text("Day $selectedDay 暂无安排，点击右上角「添加」或去「投票」排入高票地点。", fontSize = 13.sp, color = InkSecondary)
                    }
                }
            }

            itemsIndexed(dayEvents, key = { _, e -> e.id }) { idx, ev ->
                val selected = ev.id == selectedEventId
                val (icon, tintBg, tintFg) = ev.eventType.visualStyle()

                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(32.dp).padding(top = 12.dp)) {
                        Box(
                            modifier = Modifier.size(24.dp).clip(CircleShape).background(if (selected) CoralPrimary else InkPrimary),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("${idx + 1}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = SurfaceWhite)
                        }
                    }

                    Spacer(Modifier.width(6.dp))

                    SoftCard(
                        modifier = Modifier.weight(1f),
                        cornerRadius = 18.dp,
                        elevation = if (selected) 6.dp else 2.dp,
                        borderColor = if (selected) CoralPrimary else HairlineBorder,
                        onClick = { onSelectEvent(ev) },
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(tintBg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(icon, contentDescription = null, tint = tintFg, modifier = Modifier.size(18.dp))
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(ev.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${ev.startTime} · ${ev.eventType.label} · ${ev.proposedBy}", fontSize = 11.sp, color = InkSecondary)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "编辑", tint = InkSecondary,
                                        modifier = Modifier.size(20.dp).clickable { onEditEvent(ev) }.padding(2.dp))
                                    if (idx > 0) {
                                        Icon(Icons.Rounded.ArrowUpward, contentDescription = "上移", tint = InkTertiary,
                                            modifier = Modifier.size(20.dp).clickable { onMoveUp(ev) }.padding(2.dp))
                                    }
                                    if (idx < dayEvents.lastIndex) {
                                        Icon(Icons.Rounded.ArrowDownward, contentDescription = "下移", tint = InkTertiary,
                                            modifier = Modifier.size(20.dp).clickable { onMoveDown(ev) }.padding(2.dp))
                                    }
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除", tint = InkTertiary,
                                        modifier = Modifier.size(20.dp).clickable { onDelete(ev) }.padding(2.dp))
                                }
                            }
                            if (ev.note.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(ev.note, fontSize = 12.sp, color = InkSecondary, lineHeight = 18.sp)
                            }
                        }
                    }
                }

                if (idx < dayEvents.lastIndex) {
                    val next = dayEvents[idx + 1]
                    val seg = routeSegments["${ev.id}_${next.id}"]
                    if (seg != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 15.dp, top = 2.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(modifier = Modifier.width(1.5.dp).height(22.dp).background(HairlineBorder))
                            Spacer(Modifier.width(22.dp))
                            val km = String.format("%.1f km", seg.distanceMeters / 1000.0)
                            val walk = seg.distanceMeters < 1500
                            TonalBadge(
                                text = "${if (walk) "步行" else "打车"}约 ${seg.durationMinutes} 分钟 · $km",
                                backgroundColor = SurfaceSubtle,
                                textColor = InkSecondary,
                                icon = if (walk) Icons.AutoMirrored.Rounded.DirectionsWalk else Icons.Rounded.DirectionsCar
                            )
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = HairlineBorder)
                Spacer(Modifier.height(10.dp))
                Text("房间讨论 (${comments.size})", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                Spacer(Modifier.height(4.dp))
            }
            itemsIndexed(comments, key = { _, c -> c.id }) { idx, cmt ->
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                    SoftAvatar(cmt.authorName, memberAvatarTint(idx), size = 28.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(SurfaceWhite)
                            .border(0.8.dp, HairlineBorder, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(cmt.authorName, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
                            Text(cmt.timeText, fontSize = 10.sp, color = InkTertiary)
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(cmt.content, fontSize = 13.sp, color = InkSecondary, lineHeight = 18.sp)
                    }
                }
            }
        }

        Surface(color = SurfaceWhite, shadowElevation = 6.dp, border = BorderStroke(0.6.dp, HairlineBorder)) {
            Row(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SoftInputField(draftComment, { draftComment = it }, "给队友发条讨论消息…", modifier = Modifier.weight(1f))
                Spacer(Modifier.width(10.dp))
                Surface(shape = CircleShape, color = if (draftComment.isNotBlank()) CoralPrimary else SurfaceSubtle) {
                    Box(
                        modifier = Modifier.size(40.dp).clickable(enabled = draftComment.isNotBlank()) {
                            onSendComment(draftComment.trim())
                            draftComment = ""
                        },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.ArrowUpward, contentDescription = "发送",
                            tint = if (draftComment.isNotBlank()) SurfaceWhite else InkTertiary, modifier = Modifier.size(19.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun CleanVotingPoolTab(
    candidates: List<CandidatePoiUiModel>,
    selectedDay: Int,
    onVote: (CandidatePoiUiModel, VoteType) -> Unit,
    onPromote: (CandidatePoiUiModel) -> Unit,
    onProposeClick: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("把候选地点放进来和队友投票表决", fontSize = 12.sp, color = InkSecondary)
            SoftPillButton("提议地点", icon = Icons.Rounded.Add, height = 34.dp, onClick = onProposeClick)
        }
        Spacer(Modifier.height(12.dp))
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(candidates, key = { it.id }) { c ->
                val total = (c.upVotes + c.maybeVotes + c.downVotes).coerceAtLeast(1)
                val upFraction = (c.upVotes.toFloat() / total).coerceIn(0.08f, 1f)
                SoftCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp, elevation = 3.dp) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(c.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = InkPrimary, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            if (c.scheduledDay != null) {
                                TonalBadge("已排入 Day ${c.scheduledDay}", MintSoft, MintAccent, icon = Icons.Rounded.Check)
                            } else {
                                SoftPillButton("排入 Day $selectedDay", height = 32.dp, onClick = { onPromote(c) })
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text("${c.proposedBy} 推荐 · ${c.reason}", fontSize = 12.sp, color = InkSecondary)
                        Spacer(Modifier.height(10.dp))
                        Box(modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(99.dp)).background(SurfaceSubtle)) {
                            Box(modifier = Modifier.fillMaxWidth(upFraction).height(5.dp).clip(RoundedCornerShape(99.dp)).background(MintAccent))
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            VoteChoiceChip("想去 ${c.upVotes}", c.myVote == VoteType.UP, MintSoft, MintAccent) { onVote(c, VoteType.UP) }
                            VoteChoiceChip("待定 ${c.maybeVotes}", c.myVote == VoteType.MAYBE, AmberSoft, AmberAccent) { onVote(c, VoteType.MAYBE) }
                            VoteChoiceChip("太远 ${c.downVotes}", c.myVote == VoteType.DOWN, CoralSoft, CoralPrimary) { onVote(c, VoteType.DOWN) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VoteChoiceChip(label: String, selected: Boolean, selectedBg: Color, selectedFg: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) selectedBg else SurfaceSubtle)
            .border(if (selected) 1.dp else 0.dp, if (selected) selectedFg else Color.Transparent, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selected) {
            Icon(Icons.Rounded.ThumbUp, contentDescription = null, tint = selectedFg, modifier = Modifier.size(12.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(label, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, color = if (selected) selectedFg else InkSecondary)
    }
}

@Composable
private fun CleanChecklistTab(
    items: List<ChecklistItemUiModel>,
    onToggle: (ChecklistItemUiModel) -> Unit,
    onDelete: (ChecklistItemUiModel) -> Unit,
    onCycleAssignee: (ChecklistItemUiModel) -> Unit,
    onAddClick: () -> Unit,
    onImportTemplateClick: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SoftPillButton("导入模板", icon = Icons.Rounded.PlaylistAdd, containerColor = SurfaceWhite, contentColor = InkPrimary, height = 34.dp, onClick = onImportTemplateClick)
            Spacer(Modifier.weight(1f))
            SoftPillButton("新增", icon = Icons.Rounded.Add, height = 34.dp, onClick = onAddClick)
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(items, key = { _, it -> it.id }) { idx, item ->
                SoftCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 16.dp,
                    elevation = 1.dp,
                    backgroundColor = if (item.isChecked) SurfaceSubtle.copy(alpha = 0.7f) else SurfaceWhite,
                    onClick = { onToggle(item) },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 11.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier.size(22.dp).clip(CircleShape)
                                .background(if (item.isChecked) MintAccent else SurfaceWhite)
                                .border(1.5.dp, if (item.isChecked) MintAccent else InkTertiary, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (item.isChecked) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = SurfaceWhite, modifier = Modifier.size(14.dp))
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (item.isChecked) InkTertiary else InkPrimary,
                                textDecoration = if (item.isChecked) TextDecoration.LineThrough else TextDecoration.None
                            )
                            Text(item.category, fontSize = 11.sp, color = InkTertiary)
                        }
                        Row(
                            modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(SurfaceSubtle)
                                .clickable { onCycleAssignee(item) }.padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SoftAvatar(item.assigneeName, memberAvatarTint(idx), size = 20.dp)
                            Spacer(Modifier.width(4.dp))
                            Text(item.assigneeName, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
                        }
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "删除",
                            tint = InkTertiary,
                            modifier = Modifier.size(19.dp).clickable { onDelete(item) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CleanLedgerTab(
    expenses: List<TripExpenseUiModel>,
    settlements: List<SettlementTransfer>,
    onAddExpenseClick: () -> Unit,
    onDeleteExpense: (String) -> Unit
) {
    val totalCny = remember(expenses) { expenses.sumOf { it.amountCny } }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        SoftCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp, elevation = 2.dp) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("行程总花费（折合人民币）", fontSize = 11.sp, color = InkSecondary)
                        Text(String.format("¥ %.2f", totalCny), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                    }
                    SoftPillButton("记一笔", icon = Icons.Rounded.Add, height = 36.dp, onClick = onAddExpenseClick)
                }

                if (settlements.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(color = HairlineBorder)
                    Spacer(Modifier.height(8.dp))
                    Text("自动 AA 最简结算方案", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = InkSecondary)
                    Spacer(Modifier.height(6.dp))
                    settlements.forEach { tr ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${tr.fromName}  →  转给  ${tr.toName}", fontSize = 12.sp, color = InkPrimary)
                            Text(String.format("¥ %.2f", tr.amountCny), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = CoralPrimary)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(expenses, key = { it.id }) { exp ->
                SoftCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp, elevation = 1.dp, contentPadding = PaddingValues(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(AmberSoft),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.ReceiptLong, contentDescription = null, tint = AmberAccent, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(exp.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
                            Text("${exp.category} · ${exp.payerName} 付款 · ${exp.participants.size}人平摊", fontSize = 11.sp, color = InkSecondary)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(String.format("¥%.2f", exp.amountCny), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                            if (exp.currency != "CNY") {
                                Text("${exp.currency} ${exp.amount}", fontSize = 10.sp, color = InkTertiary)
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "删除账单",
                            tint = InkTertiary,
                            modifier = Modifier.size(19.dp).clickable { onDeleteExpense(exp.id) }
                        )
                    }
                }
            }
        }
    }
}
