package com.wanderpop.app.ui.buddy

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.automirrored.rounded.StickyNote2
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tencent.tencentmap.mapsdk.maps.model.LatLng

@Composable
fun PlanMenu(s: Studio) {
    val d = s.data
    when (s.sheet) {
        "加入计划" -> {
            val entry = s.draftEntry ?: s.draftStop?.let { places.getOrNull(it) } ?: return
            var selectedPlanId by remember { mutableStateOf<String?>(null) }
            val selectedPlan = d.plans.firstOrNull { it.id == selectedPlanId }
            Label("将${entry.place}加入…", 20, bold = true)
            if (selectedPlan == null) {
                d.plans.filter { it.status != "已完成" }.forEach { p ->
                    Option("${p.title} · ${p.dates}", Icons.Rounded.Map) { selectedPlanId = p.id }
                }
            } else {
                Label(selectedPlan.title, 14, Leaf, true)
                Option("重新选择计划") { selectedPlanId = null }
                val newStop = entry.asTripStop()
                val planCity =
                    selectedPlan.resolvedStops().firstOrNull()?.city.orEmpty().cityName()
                        .ifBlank { selectedPlan.title.substringBefore(" ·").cityName() }
                val stopCity = newStop.city.cityName()
                if (planCity.isNotBlank() && stopCity.isNotBlank() && planCity != stopCity) {
                    Label(
                        "跨城提醒：该地点位于 $stopCity，与当前行程主目的地 $planCity 不同；仍可按需加入，或点下方「创建新计划」。",
                        12,
                        Color(0xff9a5a18),
                        true,
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Peach)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
                (-1 .. selectedPlan.days.coerceAtLeast(1)).filter { it != 0 }.forEach { day ->
                    Option(if (day == -1) "待计划地点" else "第 $day 天", Icons.Rounded.Place) {
                        val exists = selectedPlan.allStopsIncludingPool().any { it.name == newStop.name && it.city == newStop.city }
                        if (!exists) {
                            val updated = if (day == -1) {
                                selectedPlan.withItineraryRecords(selectedPlan.allStopsIncludingPool() + newStop.copy(dayIndex = -1))
                            } else {
                                selectedPlan.replaceItineraryDay(day - 1, selectedPlan.stopsForDay(day - 1) + newStop)
                            }
                            s.savePlanToCloud(updated)
                            if (day > 0) s.auditCurrentPlan(updated, silent = true)
                        }
                        s.draftStop = null
                        s.draftEntry = null
                        s.sheet = ""
                        s.hint(if (exists) "已在计划中" else if (day == -1) "已加入待计划地点" else "已加入第 $day 天")
                    }
                }
            }
            Action("创建新计划") { s.openCreateFromTemplate(entry.place, listOf(entry.asTripStop())) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlanTabs(labels: List<String>, active: Int, select: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup().padding(horizontal = 8.dp),
    ) {
        labels.forEachIndexed { i, t ->
            val requester = remember { BringIntoViewRequester() }
            LaunchedEffect(active, t) {
                if (i == active) {
                    withFrameNanos { }
                    requester.bringIntoView()
                }
            }
            Column(
                Modifier.bringIntoViewRequester(requester)
                    .selectable(selected = i == active, role = Role.Tab, onClick = { select(i) })
                    .sizeIn(minHeight = 48.dp, minWidth = 48.dp)
                    .padding(horizontal = 11.dp),
                verticalArrangement = Arrangement.Bottom,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Label(t, 15, if (i == active) Ink else Gray, i == active)
                Spacer(Modifier.height(11.dp))
                Spacer(
                    Modifier.size(22.dp, 3.dp)
                        .background(if (i == active) Pine else Color.Transparent, CircleShape)
                )
            }
        }
    }
    HorizontalDivider(color = Hairline)
}

@Composable
fun Route(s: Studio) {
    val d = s.data
    val planId = rememberSaveable { d.plans.getOrNull(s.plan)?.id.orEmpty() }
    val initialPlan = d.plans.firstOrNull { it.id == planId } ?: run {
        Bar("行程暂不可用", s::back)
        return
    }
    // The draggable sheet subcomposes its header, map and body independently. These delegates
    // are read in each slot so a day click cannot leave a previously captured list or map active.
    val p by remember(planId, s) {
        derivedStateOf { s.data.plans.firstOrNull { it.id == planId } ?: initialPlan }
    }
    val days by remember(planId) { derivedStateOf { p.days.coerceAtLeast(1) } }
    val itineraryRefs by remember(planId) { derivedStateOf { p.itineraryStopRefs() } }
    val allStops by remember(planId) { derivedStateOf { itineraryRefs.map { it.identity } } }
    val poolStops by remember(planId) { derivedStateOf { p.itineraryPoolStops() } }
    val selectionSaver = Saver<RouteSelection, IntArray>(
        save = { intArrayOf(it.tab, it.lastDay) },
        restore = { RouteSelection(it[0], it[1]) },
    )
    var selection by rememberSaveable(planId, stateSaver = selectionSaver) {
        mutableStateOf(RouteSelection())
    }
    val section by remember(planId) { derivedStateOf { selection.tabFor(days) } }
    val safeDay by remember(planId) { derivedStateOf { selection.dayFor(days) } }
    val isSingleDayMap by remember(planId) { derivedStateOf { selection.isDayTab(days) } }
    val sheetLevelState = rememberSaveable(planId) { mutableIntStateOf(2) }
    var sheetLevel by sheetLevelState

    var travelModeIdx by rememberSaveable(planId) {
        mutableIntStateOf(transportKeys.indexOf(p.settings?.mode ?: s.preferredTravelMode()).coerceAtLeast(0))
    }
    val modeKeys = transportKeys
    val modeLabels = transportNames
    val activeMode by remember(planId) {
        derivedStateOf { modeKeys[travelModeIdx.coerceIn(modeKeys.indices)] }
    }

    var selectedStopRef by remember(planId) { mutableStateOf<ItineraryStopRef?>(null) }
    var detailReturnLevel by remember(planId) { mutableIntStateOf(2) }
    var showStopMenu by remember(planId) { mutableStateOf(false) }
    var showDayModeMenu by remember(planId) { mutableStateOf(false) }
    var focusTarget by remember(planId) { mutableStateOf<LatLng?>(null) }
    var focusToken by remember(planId) { mutableIntStateOf(0) }
    var editingLeg by remember(planId) { mutableStateOf<Pair<PlanStop, ItineraryStopRef>?>(null) }

    var adjust by remember { mutableStateOf(false) }
    var showAudit by remember { mutableStateOf(false) }
    var showAddPoi by remember { mutableStateOf(false) }
    var showHotSpotsAdd by remember { mutableStateOf(false) }
    var showCustomSpotAdd by remember { mutableStateOf(false) }
    var addTargetDayIdx by remember(planId) { mutableIntStateOf(0) }
    var editMode by remember(planId) { mutableStateOf(false) }
    var selectedForBatch by remember(planId) { mutableStateOf(setOf<Int>()) }
    var editingDayNoteForDay by remember { mutableStateOf<Int?>(null) }
    var editingStopField by remember(planId) { mutableStateOf<Pair<ItineraryStopRef, StopField>?>(null) }
    var pendingCrossCityStop by remember { mutableStateOf<Pair<PlanStop, Int>?>(null) }
    var showShareCode by remember { mutableStateOf(false) }
    var showPackingSheet by remember { mutableStateOf(false) }
    var showBudgetSheet by remember { mutableStateOf(false) }
    var showBatchMoveMenu by remember { mutableStateOf(false) }
    var showPlanMenu by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var scenarioIdx by remember { mutableIntStateOf(0) }
    val scenarioKeys = listOf("rain", "closed_or_queue", "delay", "add_stop")
    val scenarioLabels = listOf("暴雨切室内", "闭馆/排队", "延误90m", "临时加点")
    var repairPreview by remember { mutableStateOf<PlannerRepairResp?>(null) }
    var repairInput by remember { mutableStateOf<Pair<Plan, Int>?>(null) }
    var repairError by remember { mutableStateOf("") }
    var previous by remember(planId) { mutableStateOf<Plan?>(null) }
    var toolbarHeight by remember { mutableStateOf(78.dp) }
    val density = LocalDensity.current

    fun selectTab(tab: Int) {
        selection = selection.chooseTab(tab, days)
        addTargetDayIdx = if (section == days + 2) days else safeDay
        selectedStopRef = null
        showStopMenu = false
        showDayModeMenu = false
        showBatchMoveMenu = false
        editMode = false
        selectedForBatch = emptySet()
        if (sheetLevel == 0) sheetLevel = 1
    }

    fun selectDay(day: Int) = selectTab(day.coerceIn(0, days - 1) + 2)

    val dayStops by remember(planId) { derivedStateOf { p.stopsForDay(safeDay) } }
    LaunchedEffect(planId, safeDay, dayStops) { selectedForBatch = emptySet() }
    val overviewScroll = rememberScrollState()
    val dayScrolls = remember(planId, days) { List(days) { ScrollState(0) } }

    val mapRefs by remember(planId) {
        derivedStateOf { if (isSingleDayMap) itineraryRefs.filter { it.day == safeDay } else itineraryRefs }
    }
    val mapStops by remember(planId) { derivedStateOf { mapRefs.map { it.identity } } }
    val mapRouteKey by remember(planId) { derivedStateOf { s.routeKey(mapStops, activeMode) } }
    val dayRouteKey by remember(planId) { derivedStateOf { s.routeKey(dayStops, activeMode) } }
    val mapRoute by remember(planId) { derivedStateOf { s.routeCache[mapRouteKey] } }
    val dayRoute by remember(planId) { derivedStateOf { s.routeCache[dayRouteKey] } }
    val loadingRoute by remember(planId) { derivedStateOf { s.isRouteLoading(mapRouteKey) } }
    val audit by remember(planId) { derivedStateOf { s.planAudits[p.id] } }

    LaunchedEffect(mapRouteKey) {
        if (mapStops.size >= 2) s.loadDayRoute(mapStops, activeMode)
    }
    LaunchedEffect(dayRouteKey) {
        if (dayStops.size >= 2) s.loadDayRoute(dayStops, activeMode)
    }
    LaunchedEffect(p, activeMode) {
        repeat(days) { dIdx ->
            val stList = p.stopsForDay(dIdx)
            if (stList.size >= 2) s.loadDayRoute(stList, activeMode)
        }
    }
    LaunchedEffect(p.id, allStops, activeMode) {
        s.auditCurrentPlan(p, silent = true, mode = activeMode)
    }

    DisposableEffect(adjust, scenarioIdx, safeDay, activeMode, p) {
        val job =
            if (adjust) {
                repairPreview = null
                repairError = ""
                val requestPlan = p
                val requestDay = safeDay + 1
                repairInput = requestPlan to requestDay
                s.previewRepairDay(
                    plan = requestPlan,
                    mode = activeMode,
                    targetDay = requestDay,
                    scenario = scenarioKeys[scenarioIdx],
                    delayMinutes = 90,
                ) { res ->
                    if (repairInput == (requestPlan to requestDay) && p == requestPlan && safeDay + 1 == requestDay) {
                        res.onSuccess { repairPreview = it }
                            .onFailure { repairError = it.message ?: "局部修复计算失败" }
                    }
                }
            } else null
        onDispose { job?.cancel() }
    }

    fun replace(plan: Plan) {
        s.savePlanToCloud(plan)
    }

    fun applyStopChange(updated: Plan, message: String, auditPlan: Boolean = true) {
        previous = p
        replace(updated)
        selectedForBatch = emptySet()
        if (auditPlan) s.auditCurrentPlan(updated, silent = true, mode = activeMode)
        s.hint(message)
    }

    fun updateDayStops(dayIdxZero: Int, newDayStops: List<PlanStop>, hintMsg: String) {
        applyStopChange(p.replaceItineraryDay(dayIdxZero, newDayStops), hintMsg)
    }

    fun updateLegMode(ref: ItineraryStopRef, newMode: String) {
        val updated = p.updateItineraryStop(ref) { it.copy(legMode = newMode) }
        if (updated == null) {
            s.hint("该路段已变化，请重新选择")
            return
        }
        applyStopChange(updated, "已将该段交通切换为「${transportLabelFor(newMode)}」")
    }

    fun smartOptimizeDayTransport(dayIdxZero: Int) {
        val list = p.stopsForDay(dayIdxZero)
        if (list.size < 2) return
        val optimized = list.mapIndexed { idx, st ->
            if (idx == 0) st else {
                val straight = haversineMeters(list[idx - 1].lat, list[idx - 1].lng, st.lat, st.lng)
                st.copy(legMode = smartRecommendedModeForDistance(straight))
            }
        }
        updateDayStops(dayIdxZero, optimized, "已按站间距离智能分配第 ${dayIdxZero + 1} 天交通方式")
    }

    fun moveStopToDay(stop: PlanStop, fromDayZero: Int, fromIndex: Int, toDayZero: Int) {
        val updated = p.moveItineraryStops(fromDayZero, setOf(fromIndex), toDayZero)
        if (updated != p) applyStopChange(updated, "已将「${stop.name}」移到第 ${toDayZero + 1} 天")
    }

    fun moveStopToPool(stop: PlanStop, fromDayZero: Int, fromIndex: Int) {
        val updated = p.moveItineraryStops(fromDayZero, setOf(fromIndex), null)
        if (updated != p) applyStopChange(updated, "「${stop.name}」已移入待计划池")
    }

    fun updatePoolStop(index: Int, stop: PlanStop, targetDay: Int?) {
        val updated = p.updatePoolOccurrence(index, stop, targetDay)
        if (updated == null) {
            s.hint("该地点已变化，请重新选择")
            return
        }
        applyStopChange(updated, if (targetDay == null) "已移除「${stop.name}」" else "已将「${stop.name}」排入第 ${targetDay + 1} 天", targetDay != null)
    }

    val mapEntries by remember(planId) {
        derivedStateOf {
            mapRefs.map { ref ->
                val stop = ref.identity
                Entry(
                    title = stop.name, place = stop.name, image = drawableForKey(stop.coverKey),
                    author = s.data.user, tag = "D${ref.day + 1} · ${stop.city}",
                    lat = stop.lat, lng = stop.lng, city = stop.city, body = stop.address,
                    id = "route_${ref.day}_${ref.position}_${stop.name}", address = stop.address,
                )
            }
        }
    }
    val pinColors by remember(planId) {
        derivedStateOf { mapRefs.map { DayPinColors[it.day % DayPinColors.size] } }
    }
    val roadPolyline by remember(planId) {
        derivedStateOf { mapRoute?.combinedPolyline?.mapNotNull { pt -> if (pt.size >= 2) LatLng(pt[0], pt[1]) else null }.orEmpty() }
    }
    val activeDetail by remember(planId) { derivedStateOf { selectedStopRef?.resolve(p) } }
    val selectedMapEntry by remember(planId) {
        derivedStateOf {
            selectedStopRef?.let { ref ->
                mapRefs.indexOfFirst { it.samePosition(ref) }.takeIf { it >= 0 }?.let { mapEntries.getOrNull(it) }
            }
        }
    }

    fun openStop(ref: ItineraryStopRef) {
        val stop = ref.resolve(p) ?: return
        if (selectedStopRef == null) detailReturnLevel = sheetLevel
        editMode = false
        selectedForBatch = emptySet()
        showStopMenu = false
        selectedStopRef = ref
        selection = selection.withTargetDay(ref.day, days)
        addTargetDayIdx = ref.day
        focusTarget = LatLng(stop.lat, stop.lng)
        focusToken++
        sheetLevel = 1
    }

    fun closeStop() {
        selectedStopRef = null
        showStopMenu = false
        sheetLevel = detailReturnLevel
    }

    BackHandler(enabled = editMode) {
        editMode = false
        selectedForBatch = emptySet()
    }
    BackHandler(enabled = activeDetail != null) { closeStop() }
    LaunchedEffect(selectedStopRef, activeDetail) {
        if (selectedStopRef != null && activeDetail == null) closeStop()
    }

    val dayWarningCount by remember(planId) {
        derivedStateOf {
            val stops = dayStops
            (1 until stops.size).count { i ->
                evaluateLegTransport(stops[i - 1], stops[i], activeMode, dayRoute?.legs?.getOrNull(i - 1))
                    .warningMessage != null
            }
        }
    }
    val dayDateLabels by remember(planId) { derivedStateOf { List(days) { p.dayDateLabel(it) } } }
    val addTargetOptions by remember(planId) { derivedStateOf { dayDateLabels + listOf("待计划池") } }
    val tabLabels by remember(planId) {
        derivedStateOf {
            listOf("工具箱", "全程") + dayDateLabels +
                if (poolStops.isNotEmpty()) listOf("待计划(${poolStops.size})") else listOf("待计划")
        }
    }
    val mapSegments by remember(planId) {
        derivedStateOf {
            if (isSingleDayMap) buildDayMixedRouteSegments(dayStops, activeMode, dayRoute)
            else buildOverviewRouteSegments(p, activeMode, s)
        }
    }
    val mapDayBadges by remember(planId) {
        derivedStateOf {
            if (isSingleDayMap) emptyList() else buildPlanDayBadges(p, activeMode, s)
        }
    }

    // Map + 3-Snap Draggable Bottom Sheet (120fps zero-flicker full-bleed map + smooth viewport padding!)
    val topBarPadPx = with(LocalDensity.current) { 58.dp.roundToPx() }
    MapDraggableSheetScaffold(
        sheetLevel = sheetLevel,
        liveSheetLevel = sheetLevelState,
        onSheetLevelChange = { sheetLevel = it },
        modifier = Modifier.background(Milk),
        peekRatio = 0.14f,
        halfRatio = 0.56f,
        expandedRatio = 0.88f,
        sheetColor = Color.White,
        sheetCornerRadius = 28.dp,
        mapContent = { bottomPadPx ->
            if (mapEntries.isNotEmpty()) {
                TravelMap(
                    s = s,
                    items = mapEntries,
                    selected = selectedMapEntry,
                    route = true,
                    routePolyline = roadPolyline,
                    routeSegments = mapSegments,
                    dayBadges = mapDayBadges,
                    onDayBadgeClick = { dayNum ->
                        selectDay(dayNum - 1)
                    },
                    pinColors = pinColors,
                    focusTarget = focusTarget,
                    focusToken = focusToken,
                    mapTopPaddingPx = topBarPadPx,
                    mapBottomPaddingPx = bottomPadPx,
                ) { clicked ->
                    if (clicked != null) {
                        val index = mapEntries.indexOfFirst { it.id == clicked.id }
                        mapRefs.getOrNull(index)?.let(::openStop)
                    } else if (selectedStopRef != null) {
                        closeStop()
                    }
                }
            } else {
                Box(Modifier.fillMaxSize().background(Wash), contentAlignment = Alignment.Center) {
                    Label("空白行程 · 添加地点后立即生成路线地图", 13, Gray)
                }
            }
        },
        topOverlay = {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Tool(Icons.Rounded.ChevronLeft, "返回", Color.White.copy(.94f)) { if (activeDetail != null) closeStop() else s.back() }
                Spacer(Modifier.weight(1f))
                Tool(Icons.Rounded.Share, "分享行程口令", Color.White.copy(.94f)) {
                    showShareCode = true
                }
                Tool(Icons.AutoMirrored.Rounded.FactCheck, "行程体检", Color.White.copy(.94f)) {
                    showAudit = true
                }
                Box {
                    Tool(Icons.Rounded.MoreHoriz, "行程管理", Color.White.copy(.94f)) {
                        showPlanMenu = true
                    }
                    DropdownMenu(showPlanMenu, { showPlanMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("分享行程口令给队友") },
                            onClick = {
                                showPlanMenu = false
                                showShareCode = true
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("重命名行程") },
                            onClick = {
                                showPlanMenu = false
                                showRenameDialog = true
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("复制为新行程草稿") },
                            onClick = {
                                showPlanMenu = false
                                s.openCreateFromTemplate(
                                    "${p.title}（副本）",
                                    p.allStopsIncludingPool().map { it.copy(dayIndex = 0, startTime = "", endTime = "") },
                                )
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(if (p.status == "已完成") "恢复为待出发" else "标记为已完成") },
                            onClick = {
                                showPlanMenu = false
                                val nextStatus = if (p.status == "已完成") "待出发" else "已完成"
                                replace(p.copy(status = nextStatus))
                                s.hint("已更新状态：$nextStatus")
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("删除这份计划", color = Red) },
                            onClick = {
                                showPlanMenu = false
                                showDeleteDialog = true
                            },
                        )
                    }
                }
            }
        },
        floatingAboveSheet = {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val badgeLabel =
                        when {
                            section in 2..(days + 1) -> {
                                val distStr =
                                    mapRoute?.let { formatDistanceMeters(it.totalDistanceMeters) }
                                        ?: "${mapStops.size}站"
                                "${dayDateLabels.getOrElse(safeDay) { "DAY ${safeDay + 1}" }} · $distStr"
                            }
                            else -> "全程 · ${allStops.size} 站"
                        }
                    Row(
                        Modifier.shadow(5.dp, CircleShape, ambientColor = Color.Black.copy(.1f))
                            .clip(CircleShape)
                            .background(Color.White.copy(.96f))
                            .padding(horizontal = 13.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            Modifier.size(8.dp)
                                .background(
                                    if (section in 2..(days + 1)) Color(DayPinColors[safeDay % DayPinColors.size])
                                    else Pine,
                                    CircleShape,
                                )
                        )
                        Label(
                            if (loadingRoute) "$badgeLabel · 算路中…" else badgeLabel,
                            12,
                            Ink,
                            true,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Tool(Icons.Rounded.MyLocation, "聚焦路线", Color.White.copy(.96f)) {
                        mapStops.firstOrNull()?.let { st ->
                            focusTarget = LatLng(st.lat, st.lng)
                            focusToken++
                        }
                    }
                    Tool(
                        if (sheetLevel == 0) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                        if (sheetLevel == 0) "恢复列表" else "全屏地图",
                        Color.White.copy(.96f),
                    ) {
                        sheetLevel = if (sheetLevel == 0) 1 else 0
                    }
                }
            }
        },
        sheetHeader = { dragMod ->
            Column(Modifier.fillMaxWidth().then(dragMod)) {
                Box(
                    Modifier.align(Alignment.CenterHorizontally)
                        .padding(top = 10.dp, bottom = 8.dp)
                        .size(38.dp, 4.dp)
                        .background(Color(0xffd5d7d2), CircleShape)
                )
                val detail = activeDetail
                val selectedRef = selectedStopRef
                if (detail != null && selectedRef != null) {
                    val ref = selectedRef
                    StopDetailHeader(detail, dayDateLabels.getOrElse(ref.day) { "第 ${ref.day + 1} 天" }, ::closeStop) {
                        Box {
                            IconButton(onClick = { showStopMenu = true }) {
                                Icon(Icons.Rounded.MoreHoriz, "地点管理", tint = Ink)
                            }
                            DropdownMenu(showStopMenu, { showStopMenu = false }) {
                                val currentIndex = ref.indexIn(p)
                                if (currentIndex != null) {
                                    val stops = p.stopsForDay(ref.day)
                                    if (currentIndex > 0) DropdownMenuItem(text = { Text("上移一站") }, onClick = {
                                        showStopMenu = false
                                        closeStop()
                                        val updated = stops.toMutableList()
                                        val stop = updated.removeAt(currentIndex)
                                        updated.add(currentIndex - 1, stop.copy(startTime = "", endTime = ""))
                                        updateDayStops(ref.day, updated, "已将「${stop.name}」前移")
                                    })
                                    if (currentIndex < stops.lastIndex) DropdownMenuItem(text = { Text("下移一站") }, onClick = {
                                        showStopMenu = false
                                        closeStop()
                                        val updated = stops.toMutableList()
                                        val stop = updated.removeAt(currentIndex)
                                        updated.add(currentIndex + 1, stop.copy(startTime = "", endTime = ""))
                                        updateDayStops(ref.day, updated, "已将「${stop.name}」后移")
                                    })
                                    (0 until days).filter { it != ref.day }.forEach { target ->
                                        DropdownMenuItem(
                                            text = { Text("移到 ${dayDateLabels.getOrElse(target) { "第 ${target + 1} 天" }}") },
                                            onClick = {
                                                closeStop()
                                                moveStopToDay(detail, ref.day, currentIndex, target)
                                            },
                                        )
                                    }
                                    DropdownMenuItem(text = { Text("暂存到待计划池") }, onClick = {
                                        closeStop()
                                        moveStopToPool(detail, ref.day, currentIndex)
                                    })
                                    DropdownMenuItem(text = { Text("从行程移除", color = Red) }, onClick = {
                                        closeStop()
                                        updateDayStops(ref.day, stops.filterIndexed { index, _ -> index != currentIndex }, "已移除「${detail.name}」")
                                    })
                                }
                            }
                        }
                    }
                } else {
                    AnimatedVisibility(visible = sheetLevel >= 1) {
                        Column(
                            Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Label(p.title, 23, Ink, true, Modifier.weight(1f), lines = 1)
                                previous?.let { old ->
                                    IconButton(onClick = {
                                        replace(old)
                                        previous = null
                                        s.auditCurrentPlan(old, silent = true, mode = activeMode)
                                    }) {
                                        Icon(Icons.AutoMirrored.Rounded.Undo, "撤销上一次修改", tint = Pine)
                                    }
                                }
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Tag("${days}天${(days - 1).coerceAtLeast(0)}晚", Wash, Ink)
                                Label(p.dates, 12, Gray, modifier = Modifier.weight(1f), lines = 2)
                                Box(Modifier.clickable { showAudit = true }) {
                                    Tag(
                                        audit?.let { "体检 ${it.score} 分 ›" } ?: "查看体检",
                                        if ((audit?.hardCount ?: 0) > 0) Peach else Mint,
                                        if ((audit?.hardCount ?: 0) > 0) Red else Pine,
                                    )
                                }
                            }
                        }
                    }
                    PlanTabs(tabLabels, section.coerceIn(0, tabLabels.lastIndex), ::selectTab)
                }
            }
        },
        sheetBody = { extraBottomPadding ->
            if (sheetLevel >= 1) {
                val detail = activeDetail
                val selectedRef = selectedStopRef
                when {
                    detail != null && selectedRef != null -> {
                        val ref = selectedRef
                        val issues = audit?.issues.orEmpty().filter {
                            it.day == ref.day + 1 && it.stopName.isNotBlank() &&
                                (it.stopName == detail.name || detail.name.contains(it.stopName))
                        }
                        key(ref.day, ref.position, detail.name, detail.lat, detail.lng) {
                            StopDetailBody(
                                s = s,
                                stop = detail,
                                issues = issues,
                                bottomPadding = toolbarHeight + extraBottomPadding,
                                onEdit = { field -> editingStopField = ref to field },
                            )
                        }
                    }
                    section == 0 -> {
                        // 工具箱
                        Column(
                            Modifier.fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(18.dp)
                                .padding(bottom = toolbarHeight + extraBottomPadding),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                                    Panel(Modifier.clip(Round).clickable { showAudit = true }, Mint) {
                                        Label("行程体检判官", 16, Pine, true)
                                        Label(audit?.let { "${it.score} 分 · ${it.grade}" } ?: "点击体检", 24, Pine, true)
                                        Label(audit?.summary ?: "校验闭馆日、开放时间与个人避坑偏好", 13, Ink)
                                    }
                                    val planChecklist = remember(p) { p.resolvedChecklist() }
                                    val doneChk = planChecklist.count { it.checked }
                                    val planTotalCost = remember(allStops) { allStops.sumOf { it.costCny } }
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Panel(Modifier.weight(1f).clip(Round).clickable { showPackingSheet = true }, Color.White) {
                                            Icon(Icons.Rounded.Luggage, null, tint = Pine)
                                            Label("行前行李清单", 15, Ink, true)
                                            Label("已备齐 $doneChk / ${planChecklist.size} 项", 12, Pine, true)
                                        }
                                        Panel(Modifier.weight(1f).clip(Round).clickable { showBudgetSheet = true }, Color.White) {
                                            Icon(Icons.Rounded.AccountBalanceWallet, null, tint = Pine)
                                            Label("行程预算账本", 15, Ink, true)
                                            Label(if (planTotalCost > 0) "已记录 ¥$planTotalCost" else "点击记一笔花费", 12, Gray)
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Panel(Modifier.weight(1f).clip(Round).clickable { addTargetDayIdx = safeDay; showAddPoi = true }, Sky) {
                                            Icon(Icons.Rounded.AddLocationAlt, null, tint = Pine)
                                            Label("添加地点", 15, Ink, true)
                                            Label("插入 ${dayDateLabels.getOrElse(safeDay) { "第 ${safeDay + 1} 天" }}", 12, Gray)
                                        }
                                        Panel(
                                            Modifier.weight(1f).clip(Round).clickable {
                                                if (dayStops.isEmpty()) s.hint("请先添加地点") else adjust = true
                                            },
                                            Peach,
                                        ) {
                                            Icon(Icons.Rounded.Tune, null, tint = Red)
                                            Label("行中突发调整", 15, Ink, true)
                                            Label("仅重算第 ${safeDay + 1} 天", 12, Gray)
                                        }
                                    }
                                    Panel(Modifier.clip(Round).clickable { showShareCode = true }, Wash) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Icon(Icons.Rounded.Share, null, tint = Pine)
                                            Column(Modifier.weight(1f)) {
                                                Label("生成行程口令发给队友", 15, Ink, true)
                                                Label("一键复制 #WP-...#，对方粘贴即可完整复刻本行程", 12, Gray)
                                            }
                                            Icon(Icons.Rounded.ChevronRight, null, tint = Gray)
                                        }
                                    }
                                    Label("操作目标天数", 14, Ink, true)
                                    Choices(List(days) { "第 ${it + 1} 天" }, safeDay) { selection = selection.withTargetDay(it, days); addTargetDayIdx = safeDay }
                                }
                            }
                            section == 1 -> {
                                Column(
                                    Modifier.fillMaxSize().verticalScroll(overviewScroll)
                                        .padding(horizontal = 20.dp, vertical = 12.dp)
                                        .padding(bottom = toolbarHeight + extraBottomPadding),
                                    verticalArrangement = Arrangement.spacedBy(9.dp),
                                ) {
                                    repeat(days) { dayIndex ->
                                        val stops = p.stopsForDay(dayIndex)
                                        val note = p.dayNoteFor(dayIndex + 1)
                                        if (dayIndex > 0) HorizontalDivider(Modifier.padding(vertical = 9.dp), color = Hairline)
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f).clickable {
                                                selectDay(dayIndex)
                                            }) {
                                                Label(dayDateLabels.getOrElse(dayIndex) { "第 ${dayIndex + 1} 天" }, 20, Ink, true)
                                                if (note.isNotBlank()) Label(note, 13, Gray, lines = 3)
                                            }
                                            IconButton(onClick = { editingDayNoteForDay = dayIndex + 1 }) {
                                                Icon(Icons.Rounded.EditNote, "编辑当天备注", tint = Pine)
                                            }
                                            IconButton(onClick = {
                                                selectDay(dayIndex)
                                            }) {
                                                Icon(Icons.Rounded.ChevronRight, "查看当天行程", tint = Gray)
                                            }
                                        }
                                        if (stops.isEmpty()) {
                                            Action("添加当天地点", bg = Wash) {
                                                addTargetDayIdx = dayIndex
                                                showAddPoi = true
                                            }
                                        }
                                        stops.forEachIndexed { index, stop ->
                                            ItineraryStopRow(s, stop, index + 1, onClick = {
                                                openStop(ItineraryStopRef(dayIndex, index, stop))
                                            })
                                        }
                                    }
                                }
                            }
                            section == days + 2 -> {
                                // 待计划池 Tab
                                Column(
                                    Modifier.fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .padding(18.dp)
                                        .padding(bottom = toolbarHeight + extraBottomPadding),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    if (poolStops.isEmpty()) {
                                        Label("待计划池目前是空的。你可以在任意一天将站点暂存到这里，或在导入攻略时存入待计划池。", 13, Gray)
                                    } else {
                                        poolStops.forEachIndexed { poolIndex, stop ->
                                            var pickDayMenu by remember(p.id, poolIndex, stop) { mutableStateOf(false) }
                                            Surface(
                                                Modifier.fillMaxWidth(),
                                                shape = RoundedCornerShape(16.dp),
                                                color = Wash.copy(.6f),
                                            ) {
                                                Row(
                                                    Modifier.padding(14.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                ) {
                                                    Column(Modifier.weight(1f)) {
                                                        Label(stop.name, 15, Ink, true, lines = 1)
                                                        Label(stop.address.ifBlank { stop.city }, 12, Gray, lines = 1)
                                                    }
                                                    Box {
                                                        TextButton(onClick = { pickDayMenu = true }) { Text("排入某天") }
                                                        DropdownMenu(pickDayMenu, { pickDayMenu = false }) {
                                                            repeat(days) { dIdx ->
                                                                DropdownMenuItem(
                                                                    text = { Text("加入第 ${dIdx + 1} 天") },
                                                                    onClick = {
                                                                        pickDayMenu = false
                                                                        updatePoolStop(poolIndex, stop, dIdx)
                                                                    },
                                                                )
                                                            }
                                                            DropdownMenuItem(
                                                                text = { Text("删除备选", color = Red) },
                                                                onClick = {
                                                                    pickDayMenu = false
                                                                    updatePoolStop(poolIndex, stop, null)
                                                                },
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            else -> {
                                val curDayNote = p.dayNoteFor(safeDay + 1)
                                val haptic = LocalHapticFeedback.current
                                val cardGapPx = with(density) { 10.dp.toPx() }
                                var draggingUid by remember(safeDay, editMode) { mutableStateOf<String?>(null) }
                                var dragOffsetY by remember(safeDay, editMode) { mutableFloatStateOf(0f) }
                                var reorderItems by remember(safeDay, dayStops) {
                                    mutableStateOf(
                                        dayStops.mapIndexed { i, st ->
                                            "${safeDay}_${i}_${st.name}_${st.lat}_${st.lng}" to st
                                        }
                                    )
                                }
                                val latestDayStops by rememberUpdatedState(dayStops)
                                val latestUpdateDayStops by rememberUpdatedState(
                                    { list: List<PlanStop> ->
                                        updateDayStops(safeDay, list, "已调整行程顺序")
                                    }
                                )
                                val itemHeights = remember(safeDay) { mutableStateMapOf<String, Int>() }

                                fun startDrag(uid: String) {
                                    draggingUid = uid
                                    dragOffsetY = 0f
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                }

                                fun stepDrag(uid: String, deltaY: Float) {
                                    if (draggingUid != uid) draggingUid = uid
                                    dragOffsetY += deltaY
                                    val curList = reorderItems
                                    val curIdx = curList.indexOfFirst { it.first == uid }
                                    if (curIdx < 0) return
                                    val curH = (itemHeights[uid]?.toFloat() ?: 160f)
                                    val swapThreshold = (curH + cardGapPx) * 0.52f
                                    if (dragOffsetY > swapThreshold && curIdx < curList.lastIndex) {
                                        val nextUid = curList[curIdx + 1].first
                                        val nextH = (itemHeights[nextUid]?.toFloat() ?: curH) + cardGapPx
                                        val mutated = curList.toMutableList()
                                        val moved = mutated.removeAt(curIdx)
                                        mutated.add(curIdx + 1, moved)
                                        reorderItems = mutated
                                        val aChecked = curIdx in selectedForBatch
                                        val bChecked = (curIdx + 1) in selectedForBatch
                                        if (aChecked != bChecked) {
                                            val nextSel = selectedForBatch.toMutableSet()
                                            if (aChecked) nextSel.add(curIdx + 1) else nextSel.remove(curIdx + 1)
                                            if (bChecked) nextSel.add(curIdx) else nextSel.remove(curIdx)
                                            selectedForBatch = nextSel
                                        }
                                        dragOffsetY -= nextH
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    } else if (dragOffsetY < -swapThreshold && curIdx > 0) {
                                        val prevUid = curList[curIdx - 1].first
                                        val prevH = (itemHeights[prevUid]?.toFloat() ?: curH) + cardGapPx
                                        val mutated = curList.toMutableList()
                                        val moved = mutated.removeAt(curIdx)
                                        mutated.add(curIdx - 1, moved)
                                        reorderItems = mutated
                                        val aChecked = curIdx in selectedForBatch
                                        val bChecked = (curIdx - 1) in selectedForBatch
                                        if (aChecked != bChecked) {
                                            val nextSel = selectedForBatch.toMutableSet()
                                            if (aChecked) nextSel.add(curIdx - 1) else nextSel.remove(curIdx - 1)
                                            if (bChecked) nextSel.add(curIdx) else nextSel.remove(curIdx)
                                            selectedForBatch = nextSel
                                        }
                                        dragOffsetY += prevH
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }

                                fun finishDrag() {
                                    val wasDragging = draggingUid != null
                                    draggingUid = null
                                    dragOffsetY = 0f
                                    if (wasDragging) {
                                        val finalStops = reorderItems.map { it.second }
                                        if (finalStops != latestDayStops) {
                                            latestUpdateDayStops(
                                                finalStops.map { it.copy(startTime = "", endTime = "") }
                                            )
                                        }
                                    }
                                }

                                Column(
                                    Modifier.fillMaxSize()
                                        .verticalScroll(
                                            dayScrolls[safeDay.coerceIn(dayScrolls.indices)],
                                            enabled = draggingUid == null,
                                        )
                                        .padding(horizontal = 20.dp, vertical = 12.dp)
                                        .padding(bottom = toolbarHeight + extraBottomPadding),
                                    verticalArrangement = Arrangement.spacedBy(if (editMode) 10.dp else 6.dp),
                                ) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Label(dayDateLabels.getOrElse(safeDay) { "第 ${safeDay + 1} 天" }, 20, Ink, true, Modifier.weight(1f))
                                        if (editMode) {
                                            Tag("已选 ${selectedForBatch.size}", Mint, Pine)
                                        } else {
                                            IconButton(onClick = { editingDayNoteForDay = safeDay + 1 }) {
                                                Icon(Icons.Rounded.EditNote, "编辑当天备注", tint = Pine)
                                            }
                                            Box {
                                                TextButton(onClick = { showDayModeMenu = true }) {
                                                    Icon(transportIconFor(activeMode), null, Modifier.size(16.dp), if (dayWarningCount > 0) Red else Pine)
                                                    Spacer(Modifier.width(4.dp))
                                                    Label(modeLabels[travelModeIdx], 13, Pine, true)
                                                    Icon(Icons.Rounded.ArrowDropDown, "切换默认交通方式", tint = Pine)
                                                }
                                                DropdownMenu(showDayModeMenu, { showDayModeMenu = false }) {
                                                    modeLabels.forEachIndexed { idx, label ->
                                                        DropdownMenuItem(
                                                            text = { Text(label) },
                                                            leadingIcon = { Icon(transportIconFor(modeKeys[idx]), null, tint = Pine) },
                                                            onClick = { travelModeIdx = idx; showDayModeMenu = false },
                                                        )
                                                    }
                                                    if (dayWarningCount > 0) {
                                                        HorizontalDivider()
                                                        DropdownMenuItem(
                                                            text = { Text("优化 $dayWarningCount 段交通", color = Pine) },
                                                            leadingIcon = { Icon(Icons.Rounded.TipsAndUpdates, null, tint = Pine) },
                                                            onClick = { showDayModeMenu = false; smartOptimizeDayTransport(safeDay) },
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    if (editMode && dayStops.size > 1) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        ) {
                                            Icon(Icons.Rounded.DragIndicator, null, Modifier.size(15.dp), Pine)
                                            Label("按住卡片右侧 ≡ 或长按卡片，直接上下拖拽调整顺序", 12, Gray)
                                        }
                                    }
                                    if (curDayNote.isNotBlank()) {
                                        Label(curDayNote, 14, Gray, modifier = Modifier.fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp)).clickable { editingDayNoteForDay = safeDay + 1 }
                                            .padding(bottom = 6.dp), lines = 3)
                                    }
                                    if (dayStops.isEmpty()) {
                                        Column(
                                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Wash)
                                                .padding(16.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            Label("这一天还没有安排地点", 15, Ink, true)
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Action("搜索地点", Modifier.weight(1f), Pine) {
                                                    addTargetDayIdx = safeDay
                                                    showAddPoi = true
                                                }
                                                Action("热门地点", Modifier.weight(1f), Mint) {
                                                    addTargetDayIdx = safeDay
                                                    showHotSpotsAdd = true
                                                }
                                            }
                                        }
                                    }
                                    if (editMode) {
                                        reorderItems.forEachIndexed { index, (uid, stop) ->
                                            key(uid) {
                                                val selected = index in selectedForBatch
                                                val isDragging = draggingUid == uid
                                                EditableItineraryStopCard(
                                                    stop = stop,
                                                    number = index + 1,
                                                    checked = selected,
                                                    isDragging = isDragging,
                                                    dragOffsetY = if (isDragging) dragOffsetY else 0f,
                                                    modifier =
                                                        Modifier
                                                            .onGloballyPositioned { coords ->
                                                                itemHeights[uid] = coords.size.height
                                                            }
                                                            .pointerInput(uid) {
                                                                detectDragGesturesAfterLongPress(
                                                                    onDragStart = { startDrag(uid) },
                                                                    onDragEnd = { finishDrag() },
                                                                    onDragCancel = { finishDrag() },
                                                                    onDrag = { change, dragAmount ->
                                                                        change.consume()
                                                                        stepDrag(uid, dragAmount.y)
                                                                    },
                                                                )
                                                            },
                                                    dragHandleModifier =
                                                        Modifier.pointerInput(uid) {
                                                            detectDragGestures(
                                                                onDragStart = { startDrag(uid) },
                                                                onDragEnd = { finishDrag() },
                                                                onDragCancel = { finishDrag() },
                                                                onDrag = { change, dragAmount ->
                                                                    change.consume()
                                                                    stepDrag(uid, dragAmount.y)
                                                                },
                                                            )
                                                        },
                                                    onToggleCheck = {
                                                        selectedForBatch =
                                                            if (selected) selectedForBatch - index
                                                            else selectedForBatch + index
                                                    },
                                                )
                                            }
                                        }
                                    } else {
                                        dayStops.forEachIndexed { index, stop ->
                                            if (index > 0) {
                                                val origin = dayStops[index - 1]
                                                ItineraryLegRow(origin, stop, activeMode, dayRoute?.legs?.getOrNull(index - 1)) {
                                                    editingLeg = origin to ItineraryStopRef(safeDay, index, stop)
                                                }
                                            }
                                            ItineraryStopRow(
                                                s, stop, index + 1, editing = false, checked = false,
                                                onClick = { openStop(ItineraryStopRef(safeDay, index, stop)) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
        },
        bottomOverlay = {
            val detail = activeDetail
            val selectedRef = selectedStopRef
            Box(Modifier.fillMaxWidth().onSizeChanged { toolbarHeight = with(density) { it.height.toDp() } }) {
                if (detail != null && selectedRef != null) {
                    val ref = selectedRef
                    StopDetailActions(detail, { field -> editingStopField = ref to field }) {
                        s.hint("未找到可用的地图导航应用")
                    }
                } else if (editMode) {
                    // Batch Edit Toolbar: 4 evenly distributed controls across full width!
                    val allChecked = dayStops.isNotEmpty() && selectedForBatch.size == dayStops.size
                    val hasSelection = selectedForBatch.isNotEmpty()
                    ItineraryActionBar {
                        StopAction(
                            label = if (allChecked) "取消全选" else "全选",
                            icon = if (allChecked) Icons.Rounded.RemoveDone else Icons.Rounded.DoneAll,
                            modifier = Modifier.weight(1f),
                        ) {
                            selectedForBatch =
                                if (allChecked) emptySet() else dayStops.indices.toSet()
                        }
                        Box(Modifier.weight(1f)) {
                            Column(
                                Modifier.fillMaxWidth()
                                    .heightIn(min = 55.dp)
                                    .clip(RoundedCornerShape(15.dp))
                                    .background(if (hasSelection) Wash else Wash.copy(alpha = 0.55f))
                                    .clickable(enabled = hasSelection, role = Role.Button) {
                                        showBatchMoveMenu = true
                                    }
                                    .padding(vertical = 7.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.DriveFileMove,
                                    null,
                                    Modifier.size(21.dp),
                                    if (hasSelection) Pine else Gray.copy(alpha = 0.55f),
                                )
                                Label("移天", 12, if (hasSelection) Pine else Gray.copy(alpha = 0.55f), true, lines = 1)
                            }
                            DropdownMenu(showBatchMoveMenu, { showBatchMoveMenu = false }) {
                                (0 until days).filter { it != safeDay }.forEach { targetD ->
                                    DropdownMenuItem(
                                        text = { Text("移至 ${dayDateLabels.getOrElse(targetD) { "第 ${targetD + 1} 天" }}") },
                                        onClick = {
                                            showBatchMoveMenu = false
                                            val count = selectedForBatch.size
                                            val updated = p.moveItineraryStops(safeDay, selectedForBatch, targetD)
                                            if (updated != p) applyStopChange(updated, "已批量移动 $count 站到 ${dayDateLabels.getOrElse(targetD) { "第 ${targetD + 1} 天" }}")
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("暂存到待计划池") },
                                    onClick = {
                                        showBatchMoveMenu = false
                                        val count = selectedForBatch.size
                                        val updated = p.moveItineraryStops(safeDay, selectedForBatch, null)
                                        if (updated != p) applyStopChange(updated, "已将 $count 站移入待计划池")
                                    },
                                )
                            }
                        }
                        Column(
                            Modifier.weight(1f)
                                .heightIn(min = 55.dp)
                                .clip(RoundedCornerShape(15.dp))
                                .background(if (hasSelection) Red.copy(alpha = 0.10f) else Wash.copy(alpha = 0.55f))
                                .clickable(enabled = hasSelection, role = Role.Button) {
                                    val cnt = selectedForBatch.size
                                    applyStopChange(p.removeItineraryStops(safeDay, selectedForBatch), "已批量移除 $cnt 个地点")
                                    selectedForBatch = emptySet()
                                }
                                .padding(vertical = 7.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                null,
                                Modifier.size(21.dp),
                                if (hasSelection) Red else Gray.copy(alpha = 0.55f),
                            )
                            Label(
                                if (hasSelection) "删除(${selectedForBatch.size})" else "删除",
                                12,
                                if (hasSelection) Red else Gray.copy(alpha = 0.55f),
                                true,
                                lines = 1,
                            )
                        }
                        StopAction(
                            label = "完成",
                            icon = Icons.Rounded.Check,
                            modifier = Modifier.weight(1f),
                            primary = true,
                        ) {
                            editMode = false
                            selectedForBatch = emptySet()
                        }
                    }
                } else {
                    ItineraryActionBar {
                        StopAction("添加", Icons.Rounded.Add, Modifier.weight(1f)) {
                            addTargetDayIdx = if (section == days + 2) days else safeDay
                            showAddPoi = true
                        }
                        StopAction("编辑", Icons.Rounded.Checklist, Modifier.weight(1f)) {
                            if (!isSingleDayMap) selectDay(safeDay)
                            editMode = true
                            selectedForBatch = emptySet()
                        }
                        StopAction("调整", Icons.Rounded.Tune, Modifier.weight(1f)) {
                            if (dayStops.isNotEmpty()) adjust = true else s.hint("请先添加地点")
                        }
                        StopAction("问 AI", Icons.Rounded.AutoAwesome, Modifier.weight(1f), primary = true) {
                            s.chatWithPlan(p.id)
                        }
                    }
                }
            }
        },
    )

    // Per-Leg Smart Transport Selector ModalBottomSheet (exact Screenshot 3!)
    editingLeg?.let { (origin, ref) ->
        val dest = ref.resolve(p)
        if (dest != null) {
            TransportModeSheet(
                origin = origin, dest = dest, currentMode = dest.legMode.ifBlank { activeMode },
                onDismiss = { editingLeg = null },
                onSelectMode = { chosen -> updateLegMode(ref, chosen); editingLeg = null },
            )
        } else LaunchedEffect(ref) { editingLeg = null }
    }

    // Reliable destination city detection even for empty or renamed plans (never leaks Xi'an!)
    val planCity =
        remember(p, allStops, s.detectedCity) {
            allStops.firstOrNull()?.city?.cityName()?.takeIf { it.isNotBlank() }
                ?: p.settings?.hotelAnchor?.city?.cityName()?.takeIf { it.isNotBlank() }
                ?: listOf("西安", "厦门", "成都", "大理", "杭州", "重庆", "北京", "上海", "青岛", "南京", "长沙", "广州", "深圳", "苏州", "丽江", "三亚")
                    .firstOrNull { p.title.contains(it) }
                ?: s.detectedCity.cityName().ifBlank { "西安" }
        }

    fun commitAddedStop(basePlan: Plan, added: PlanStop, targetIdx: Int) {
        val dayCount = basePlan.days.coerceAtLeast(1)
        if (targetIdx !in 0 until dayCount) {
            val updated = basePlan.withItineraryRecords(basePlan.allStopsIncludingPool() + added.copy(dayIndex = -1))
            applyStopChange(updated, "已暂存「${added.name}」到待计划池", auditPlan = false)
            return
        }
        val dayLabel = basePlan.dayDateLabel(targetIdx)
        val targetDayStops = basePlan.stopsForDay(targetIdx)
        when (added.stopKind) {
            "hotel" -> {
                val settings = basePlan.settings ?: TripSettings(
                    departure = basePlan.departureMillis(), pace = 1, mode = activeMode, lateStart = false, avoidQueues = true,
                )
                val nextSettings = settings.copy(
                    hotelAnchor = settings.hotelAnchor ?: added,
                    dayHotels = settings.dayHotels + ((targetIdx + 1) to added),
                )
                val updated = basePlan.replaceItineraryDay(targetIdx, targetDayStops + added).copy(settings = nextSettings)
                applyStopChange(updated, "已将住宿「${added.name}」安排在 $dayLabel 晚间")
                return
            }
            "transit" -> {
                val insertAtTop = targetIdx == 0 && targetDayStops.isNotEmpty()
                val updatedStops = if (insertAtTop) listOf(added) + targetDayStops else targetDayStops + added
                applyStopChange(
                    basePlan.replaceItineraryDay(targetIdx, updatedStops),
                    if (insertAtTop) "已将到达枢纽「${added.name}」置于 $dayLabel 首站"
                    else "已将交通枢纽「${added.name}」安排在 $dayLabel 末站",
                )
                return
            }
        }
        if (targetDayStops.isEmpty()) {
            applyStopChange(basePlan.replaceItineraryDay(targetIdx, listOf(added)), "已添加「${added.name}」到 $dayLabel")
            return
        }

        val before = p
        if (basePlan != before) replace(basePlan)
        val requestPlan = s.data.plans.firstOrNull { it.id == basePlan.id } ?: return
        val requestedMode = activeMode
        fun appendToLatest() {
            val latest = s.data.plans.firstOrNull { it.id == basePlan.id } ?: return
            if (latest.allStopsIncludingPool().any { it.name == added.name && it.city == added.city }) return
            if (targetIdx !in 0 until latest.days.coerceAtLeast(1)) {
                applyStopChange(latest.withItineraryRecords(latest.allStopsIncludingPool() + added.copy(dayIndex = -1)), "原目标天数已变化，地点已暂存")
            } else {
                applyStopChange(latest.replaceItineraryDay(targetIdx, latest.stopsForDay(targetIdx) + added), "已添加「${added.name}」到 ${latest.dayDateLabel(targetIdx)}")
            }
        }
        s.previewRepairDay(
            plan = requestPlan, mode = requestedMode, targetDay = targetIdx + 1,
            scenario = "add_stop", newStop = added,
        ) { result ->
            val repair = result.getOrNull()
            val containsAdded = repair?.daysPlan?.firstOrNull { it.day == targetIdx + 1 }
                ?.stops?.any { it.name == added.name && it.city.cityName() == added.city.cityName() } == true
            if (repair != null && containsAdded &&
                s.applyRepairResult(requestPlan, repair, targetDay = targetIdx + 1, addedStop = added)) {
                previous = before
            } else appendToLatest()
        }
    }

    // Add real same-city locked POI with live target-day dropdown, hotel/transit modes, and 1-tap cross-city upgrade!
    if (showAddPoi) {
        val targetIdx = addTargetDayIdx.coerceIn(0, days)
        val isTargetPool = targetIdx == days
        PoiSearchDialog(
            cityHint = planCity,
            userLat = allStops.firstOrNull()?.lat ?: s.userLat,
            userLng = allStops.firstOrNull()?.lng ?: s.userLng,
            title = "搜索并添加地点",
            targetDayOptions = addTargetOptions,
            selectedTargetDayIndex = targetIdx,
            onTargetDayIndexChange = { addTargetDayIdx = it },
            showKindShortcuts = true,
            autoFocus = true,
            onOpenHotSpots = { showHotSpotsAdd = true },
            onOpenCustom = { showCustomSpotAdd = true },
            onDismiss = { showAddPoi = false },
            onSelectWithKind = { poi, kind ->
                val destination = planCity
                val baseStop = poi.asTripStop(destination)
                val added =
                    baseStop.copy(
                        dayIndex = if (isTargetPool) -1 else targetIdx + 1,
                        stopKind = kind,
                        isIndoor = baseStop.isIndoor || kind == "hotel" || kind == "transit",
                        durationMin =
                            when (kind) {
                                "hotel" -> 30
                                "transit" -> 40
                                else -> baseStop.durationMin
                            },
                        tip =
                            when (kind) {
                                "hotel" -> "当晚入住 / 放行李"
                                "transit" -> "交通枢纽到达/出发"
                                else -> baseStop.tip
                            },
                    )
                if (p.allStopsIncludingPool().any { it.name == added.name }) {
                    s.hint("这个地点已经在行程里")
                    return@PoiSearchDialog
                }
                if (p.settings?.allowMultiCity != true && destination.isNotBlank() && added.city != destination) {
                    pendingCrossCityStop = added to targetIdx
                    return@PoiSearchDialog
                }
                commitAddedStop(p, added, targetIdx)
            },
        )
    }

    // 1-Tap Cross-City Upgrade Dialog when adding a spot from another city (B3)
    pendingCrossCityStop?.let { (crossStop, targetIdx) ->
        val dayText = addTargetOptions.getOrElse(targetIdx) { "第 ${targetIdx + 1} 天" }
        AlertDialog(
            onDismissRequest = { pendingCrossCityStop = null },
            title = { Text("切换为跨城行程并加入？") },
            text = {
                Text(
                    "「${crossStop.name}」位于 ${crossStop.city}，而当前行程为 ${planCity} 单城计划。\n\n一键开启跨城模式后，系统将自动保留两城动线并加入「$dayText」。"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val baseSettings =
                            p.settings
                                ?: TripSettings(
                                    departure = p.departureMillis(),
                                    pace = 1,
                                    mode = activeMode,
                                    lateStart = false,
                                    avoidQueues = true,
                                )
                        val upgradedPlan = p.copy(settings = baseSettings.copy(allowMultiCity = true))
                        pendingCrossCityStop = null
                        commitAddedStop(upgradedPlan, crossStop, targetIdx)
                    }
                ) { Text("开启跨城并加入", color = Pine, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            pendingCrossCityStop = null
                            commitAddedStop(p, crossStop, days)
                        }
                    ) { Text("仅存待计划池", color = Gray) }
                    TextButton(onClick = { pendingCrossCityStop = null }) { Text("取消") }
                }
            },
        )
    }

    if (showHotSpotsAdd) {
        val targetIdx = addTargetDayIdx.coerceIn(0, days)
        val isTargetPool = targetIdx == days
        HotSpotsPickerSheet(
            city = planCity,
            alreadySelectedNames = p.allStopsIncludingPool().map { it.name }.toSet(),
            anchorLat = allStops.firstOrNull()?.lat,
            anchorLng = allStops.firstOrNull()?.lng,
            targetDayOptions = addTargetOptions,
            selectedTargetDayIndex = targetIdx,
            onTargetDayIndexChange = { addTargetDayIdx = it },
            onDismiss = { showHotSpotsAdd = false },
            onConfirmAdd = { batch ->
                val fresh = batch.filter { st -> p.allStopsIncludingPool().none { it.name == st.name } }
                if (fresh.isNotEmpty()) {
                    if (isTargetPool) {
                        previous = p
                        val pooled = fresh.map { it.copy(dayIndex = -1) }
                        replace(p.withItineraryRecords(p.allStopsIncludingPool() + pooled))
                        s.hint("已批量暂存 ${pooled.size} 个${planCity}热门地点到待计划池")
                    } else {
                        val tagged = fresh.map { it.copy(dayIndex = targetIdx + 1) }
                        updateDayStops(
                            targetIdx,
                            p.stopsForDay(targetIdx) + tagged,
                            "已批量加入 ${tagged.size} 个${planCity}热门地点到 ${dayDateLabels.getOrElse(targetIdx) { "第 ${targetIdx + 1} 天" }}",
                        )
                    }
                }
            },
        )
    }

    if (showCustomSpotAdd) {
        val targetIdx = addTargetDayIdx.coerceIn(0, days)
        val isTargetPool = targetIdx == days
        CustomSpotDialog(
            city = planCity,
            fallbackLat = allStops.firstOrNull()?.lat ?: s.userLat ?: 34.219,
            fallbackLng = allStops.firstOrNull()?.lng ?: s.userLng ?: 108.964,
            onDismiss = { showCustomSpotAdd = false },
            onAdd = { stop ->
                if (isTargetPool) {
                    previous = p
                    replace(p.withItineraryRecords(p.allStopsIncludingPool() + stop.copy(dayIndex = -1)))
                    s.hint("已暂存自定义地点「${stop.name}」到待计划池")
                } else {
                    val tagged = stop.copy(dayIndex = targetIdx + 1)
                    updateDayStops(
                        targetIdx,
                        p.stopsForDay(targetIdx) + tagged,
                        "已添加自定义地点「${stop.name}」到 ${dayDateLabels.getOrElse(targetIdx) { "第 ${targetIdx + 1} 天" }}",
                    )
                }
                showCustomSpotAdd = false
            },
        )
    }

    // Per-Day Note Editor Dialog (A3)
    editingDayNoteForDay?.let { targetDayNum ->
        var noteDraft by remember(p.id, targetDayNum) { mutableStateOf(p.dayNoteFor(targetDayNum)) }
        AlertDialog(
            onDismissRequest = { editingDayNoteForDay = null },
            title = { Text("${dayDateLabels.getOrElse(targetDayNum - 1) { "第 $targetDayNum 天" }} · 当天备注") },
            text = {
                Field("记录当天注意事项、证件或交通提醒", noteDraft, multi = true) {
                    noteDraft = it.take(160)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        previous = p
                        replace(p.withDayNote(targetDayNum, noteDraft))
                        editingDayNoteForDay = null
                        s.hint("已保存当天备注")
                    }
                ) { Text("保存", color = Pine) }
            },
            dismissButton = {
                TextButton(onClick = { editingDayNoteForDay = null }) { Text("取消") }
            },
        )
    }

    editingStopField?.let { (ref, field) ->
        val stop = ref.resolve(p)
        if (stop != null) {
            StopFieldEditor(stop, field, onDismiss = { editingStopField = null }) { updatedStop ->
                val updated = p.updateItineraryStop(ref) { current ->
                    when (field) {
                        StopField.Note -> current.copy(userNote = updatedStop.userNote)
                        StopField.Booking -> current.copy(booked = updatedStop.booked, userNote = updatedStop.userNote)
                        StopField.Cost -> current.copy(costCny = updatedStop.costCny)
                    }
                }
                if (updated != null) {
                    previous = p
                    replace(updated)
                    s.hint("已保存「${stop.name}」${field.title}")
                } else s.hint("该地点已变化，请重新选择")
                editingStopField = null
            }
        } else LaunchedEffect(ref) { editingStopField = null }
    }

    if (showShareCode) {
        SharePlanCodeDialog(
            plan = p,
            onDismiss = { showShareCode = false },
            onCopied = { s.hint("行程口令已复制到剪贴板") },
        )
    }

    if (showPackingSheet) {
        PackingChecklistSheet(
            plan = p,
            onDismiss = { showPackingSheet = false },
            onUpdateChecklist = { nextList ->
                replace(p.withChecklist(nextList))
            },
        )
    }

    if (showBudgetSheet) {
        TripBudgetSheet(
            plan = p,
            onDismiss = { showBudgetSheet = false },
            onEditStopCost = { dayIndex, stopIndex ->
                p.stopsForDay(dayIndex).getOrNull(stopIndex)?.let { stop ->
                    editingStopField = ItineraryStopRef(dayIndex, stopIndex, stop) to StopField.Cost
                }
            },
        )
    }

    // M7.2 Explainable Audit Sheet Dialog
    if (showAudit) {
        val currentAudit = audit
        AlertDialog(
            onDismissRequest = { showAudit = false },
            title = {
                Text(if (currentAudit != null) "行程体检判官 · ${currentAudit.score} 分（${currentAudit.grade}）" else "行程体检判官")
            },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (s.bannerPlanId == p.id && s.lastRepairBanner.isNotBlank()) {
                        Label(s.lastRepairBanner, 13, Leaf, true)
                    }
                    if (currentAudit == null) {
                        Label("正在校验开放时间、闭馆日、亮灯时段与个人雷区…", 13, Gray)
                    } else {
                        Label(currentAudit.summary, 13, if (currentAudit.hardCount > 0) Red else Leaf, true)
                        if (currentAudit.issues.isEmpty()) {
                            Tag("零硬伤 · 可放心出发", Mint, Leaf)
                        } else {
                            currentAudit.issues.forEach { iss ->
                                Surface(
                                    shape = Round,
                                    color = if (iss.severity == "HARD") Peach else Fog,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Label(
                                            "[${if (iss.severity == "HARD") "硬伤" else "提醒"}] ${iss.title}",
                                            13,
                                            if (iss.severity == "HARD") Red else Ink,
                                            true,
                                        )
                                        Label(iss.detail, 12, Ink)
                                        Label("建议：${iss.suggestion}", 12, Leaf, true)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showAudit = false
                        val before = p
                        s.smartReschedulePlan(before, mode = activeMode) { _, _ -> previous = before }
                    },
                    enabled = !s.plannerBusy,
                ) {
                    Text(if (s.plannerBusy) "重排中…" else "一键智能重排修复")
                }
            },
            dismissButton = { TextButton({ showAudit = false }) { Text("关闭") } },
        )
    }

    // M7.3 Millisecond Local Repair Dialog
    if (adjust && dayStops.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { adjust = false },
            title = { Text("行中突发调整 · 仅重算第 ${safeDay + 1} 天") },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    scenarioLabels.chunked(2).forEachIndexed { row, labels ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            labels.forEachIndexed { col, label ->
                                val index = row * 2 + col
                                Action(
                                    label,
                                    Modifier.weight(1f),
                                    if (index == scenarioIdx) Mint else Fog,
                                ) {
                                    if (index == 3) {
                                        adjust = false
                                        addTargetDayIdx = safeDay
                                        showAddPoi = true
                                    } else if (index != scenarioIdx) {
                                        repairPreview = null
                                        scenarioIdx = index
                                    }
                                }
                            }
                        }
                    }
                    when {
                        s.plannerBusy && repairPreview == null -> Label("正在调整第 ${safeDay + 1} 天…", 13, Gray)
                        repairError.isNotBlank() -> Label(repairError, 13, Red)
                        repairPreview != null -> {
                            val rep = repairPreview!!
                            val df = rep.diff
                            val lockLabel =
                                if (df != null && df.lockedDays.isNotEmpty())
                                    "${rep.elapsedMs} ms · 第 ${df.lockedDays.joinToString("、")} 天 100% 锁定未动"
                                else "${rep.elapsedMs} ms · 单日局部重排完成"
                            Tag(lockLabel, Mint, Leaf)
                            if (df != null) {
                                Label(df.summary, 13, Ink, true)
                                if (df.removed.isNotEmpty()) Label("移除：${df.removed.joinToString("、")}", 12, Red)
                                if (df.added.isNotEmpty()) Label("新增：${df.added.joinToString("、")}", 12, Leaf, true)
                                df.timeShifted.take(4).forEach { sh ->
                                    Label("顺延：${sh.name}  ${sh.from} → ${sh.to}", 12, Gray)
                                }
                            }
                            rep.audit?.let { nextAud ->
                                val prevScore = audit?.score ?: 100
                                Label(
                                    "修复后体检分：$prevScore → ${nextAud.score} 分（${nextAud.grade}）",
                                    12,
                                    if (nextAud.hardCount == 0 && nextAud.score >= prevScore) Leaf else Red,
                                    true,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val rep = repairPreview ?: return@TextButton
                        val input = repairInput ?: return@TextButton
                        if (p != input.first || safeDay + 1 != input.second) {
                            s.hint("行程已变化，请重新计算")
                            return@TextButton
                        }
                        if (s.applyRepairResult(input.first, rep, targetDay = input.second)) previous = input.first
                        adjust = false
                    },
                    enabled =
                        repairPreview?.audit?.let {
                            it.hardCount == 0 && it.score >= (audit?.score ?: 0)
                        } == true && !s.plannerBusy && repairInput == (p to (safeDay + 1)),
                ) {
                    Text(
                        if (
                            repairPreview?.audit?.let {
                                it.hardCount > 0 || it.score < (audit?.score ?: 0)
                            } == true
                        )
                            "请换一种方案"
                        else "应用局部修复"
                    )
                }
            },
            dismissButton = { TextButton({ adjust = false }) { Text("取消") } },
        )
    }

    if (showRenameDialog) {
        var titleDraft by remember(p.id) { mutableStateOf(p.title) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("重命名行程") },
            text = { Field("输入新的行程名称", titleDraft) { titleDraft = it.take(48) } },
            confirmButton = {
                TextButton(
                    enabled = titleDraft.trim().isNotBlank(),
                    onClick = {
                        replace(p.copy(title = titleDraft.trim()))
                        showRenameDialog = false
                        s.hint("行程名称已更新")
                    },
                ) { Text("保存") }
            },
            dismissButton = { TextButton({ showRenameDialog = false }) { Text("取消") } },
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("删除这份出行计划？") },
            text = { Text("删除后将从云端和本地移除「${p.title}」，不可恢复。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        s.deletePlan(p)
                        s.back()
                    }
                ) { Text("确认删除", color = Red) }
            },
            dismissButton = { TextButton({ showDeleteDialog = false }) { Text("取消") } },
        )
    }
}
