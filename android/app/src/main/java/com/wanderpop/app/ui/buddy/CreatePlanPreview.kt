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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.tencent.tencentmap.mapsdk.maps.model.LatLng

@Composable
internal fun PreviewPage(
    s: Studio,
    preview: TripPreview,
    auditing: Boolean,
    adjust: () -> Unit,
    onReorderInDay: (Int, Int, Int) -> Unit,
    onUpdateLegMode: (String, String) -> Unit,
    onSmartOptimizeTransport: () -> Unit,
    onMoveToDay: (PlanStop, Int) -> Unit,
    onMoveToPool: (PlanStop) -> Unit,
    onRemoveStop: (PlanStop) -> Unit,
    onPromoteFromPool: (PlanStop, Int) -> Unit,
    onAutoRepair: () -> Unit,
    rename: (String) -> Unit,
) {
    val plan = preview.plan
    val settings = plan.settings!!
    val scheduledStops = plan.resolvedStops()
    val poolStops = plan.unplannedStops()

    // 3-Snap Draggable Bottom Sheet over Full-Bleed Live Tencent Map!
    var sheetLevel by rememberSaveable { mutableIntStateOf(1) } // 0=全屏地图, 1=半屏联动, 2=展开列表
    var activeTab by rememberSaveable { mutableIntStateOf(0) } // 0=全程, 1..days=D1..Dn, days+1=待计划
    var focusedStopName by remember { mutableStateOf("") }
    var focusTarget by remember { mutableStateOf<LatLng?>(null) }
    var focusToken by remember { mutableIntStateOf(0) }
    var expandInsights by rememberSaveable { mutableStateOf(false) }
    var editingLeg by remember { mutableStateOf<Pair<PlanStop, PlanStop>?>(null) }

    val visibleMapStops =
        remember(plan, activeTab) {
            if (activeTab in 1..plan.days) plan.stopsForDay(activeTab - 1) else scheduledStops
        }
    val mapEntries =
        remember(visibleMapStops) {
            visibleMapStops.map { st ->
                Entry(
                    title = st.name,
                    place = st.name,
                    image = drawableForKey(st.coverKey),
                    author = "",
                    tag = "D${st.dayIndex.coerceAtLeast(1)} · ${st.city}",
                    lat = st.lat,
                    lng = st.lng,
                    city = st.city,
                    body = st.address,
                    id = "prev_${st.dayIndex}_${st.name}",
                    address = st.address,
                )
            }
        }
    val pinColors =
        remember(visibleMapStops) {
            visibleMapStops.map { st ->
                val dIdx = (st.dayIndex - 1).coerceAtLeast(0)
                DayPinColors[dIdx % DayPinColors.size]
            }
        }

    val routeKey = s.routeKey(visibleMapStops, settings.mode)
    val activeRoute = s.routeCache[routeKey]
    val loadingRoute = s.isRouteLoading(routeKey)
    LaunchedEffect(routeKey) {
        if (visibleMapStops.size >= 2) s.loadDayRoute(visibleMapStops, settings.mode)
    }
    LaunchedEffect(plan, settings.mode) {
        repeat(plan.days) { dIdx ->
            val stList = plan.stopsForDay(dIdx)
            if (stList.size >= 2) s.loadDayRoute(stList, settings.mode)
        }
    }
    val roadPolyline =
        remember(activeRoute) {
            activeRoute
                ?.combinedPolyline
                ?.mapNotNull { pt -> if (pt.size >= 2) LatLng(pt[0], pt[1]) else null }
                .orEmpty()
        }
    val selectedEntry = mapEntries.firstOrNull { it.place == focusedStopName }
    val modeLabel = transportNames[transportKeys.indexOf(settings.mode).coerceAtLeast(0)]
    val hasFixableIssue =
        preview.audit?.let { it.hardCount > 0 || it.issues.any { iss -> iss.code == "NO_LUNCH_STOP" } } == true

    // Smart transport mismatch count across the entire preview!
    val totalTransportWarnings =
        remember(plan, settings.mode) {
            (0 until plan.days).sumOf { dIdx ->
                val list = plan.stopsForDay(dIdx)
                val dr = s.routeCache[s.routeKey(list, settings.mode)]
                (1 until list.size).count { i ->
                    evaluateLegTransport(list[i - 1], list[i], settings.mode, dr?.legs?.getOrNull(i - 1))
                        .warningMessage != null
                }
            }
        }

    val dayDateLabels = remember(plan) { List(plan.days) { plan.dayDateLabel(it) } }
    val tabLabels =
        remember(dayDateLabels, poolStops.size) {
            listOf("全程") +
                dayDateLabels +
                if (poolStops.isNotEmpty()) listOf("待计划(${poolStops.size})") else emptyList()
        }

    val isSingleDayPreview = activeTab in 1..plan.days
    val previewSegments =
        remember(plan, isSingleDayPreview, visibleMapStops, settings.mode, activeRoute, s.routeCache) {
            if (isSingleDayPreview) buildDayMixedRouteSegments(visibleMapStops, settings.mode, activeRoute)
            else buildOverviewRouteSegments(plan, settings.mode, s)
        }
    val previewDayBadges =
        remember(plan, isSingleDayPreview, settings.mode, s.routeCache) {
            if (isSingleDayPreview) emptyList() else buildPlanDayBadges(plan, settings.mode, s)
        }
    val focusedStop = remember(scheduledStops, focusedStopName) { scheduledStops.firstOrNull { it.name == focusedStopName } }

    MapDraggableSheetScaffold(
        sheetLevel = sheetLevel,
        onSheetLevelChange = { sheetLevel = it },
        modifier = Modifier.background(Milk),
        peekRatio = 0.15f,
        halfRatio = 0.56f,
        expandedRatio = 0.90f,
        sheetColor = Color.White,
        sheetCornerRadius = 28.dp,
        mapContent = { bottomPadPx ->
            if (mapEntries.isNotEmpty()) {
                TravelMap(
                    s = s,
                    items = mapEntries,
                    selected = selectedEntry,
                    route = true,
                    routePolyline = roadPolyline,
                    routeSegments = previewSegments,
                    dayBadges = previewDayBadges,
                    onDayBadgeClick = { dayNum ->
                        activeTab = dayNum.coerceIn(1, plan.days)
                        focusedStopName = ""
                        if (sheetLevel == 0) sheetLevel = 1
                    },
                    pinColors = pinColors,
                    focusTarget = focusTarget,
                    focusToken = focusToken,
                    mapBottomPaddingPx = bottomPadPx,
                ) { clicked ->
                    if (clicked != null) {
                        focusedStopName = clicked.place
                        focusTarget = LatLng(clicked.lat, clicked.lng)
                        focusToken++
                    } else {
                        focusedStopName = ""
                    }
                }
            }
        },
        floatingAboveSheet = {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                focusedStop?.let { st ->
                    val stDayLabel =
                        dayDateLabels.getOrElse((st.dayIndex - 1).coerceAtLeast(0)) {
                            "DAY ${st.dayIndex.coerceAtLeast(1)}"
                        }
                    FocusedStopMapCard(
                        stop = st,
                        dayLabel = stDayLabel,
                        onDismiss = { focusedStopName = "" },
                    )
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val badge =
                        if (activeTab in 1..plan.days) {
                            val distStr =
                                activeRoute?.let { formatDistanceMeters(it.totalDistanceMeters) }
                                    ?: "${visibleMapStops.size}站"
                            "${dayDateLabels.getOrElse(activeTab - 1) { "DAY $activeTab" }} · $distStr"
                        } else {
                            val distStr =
                                activeRoute?.let { formatDistanceMeters(it.totalDistanceMeters) }
                                    ?: "${scheduledStops.size}站"
                            "全程 · $distStr"
                        }
                    Row(
                        Modifier.shadow(5.dp, CircleShape, ambientColor = Color.Black.copy(.1f))
                            .clip(CircleShape)
                            .background(Color.White.copy(.96f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            Modifier.size(8.dp)
                                .background(
                                    if (activeTab in 1..plan.days) Color(DayPinColors[(activeTab - 1) % DayPinColors.size])
                                    else Pine,
                                    CircleShape,
                                )
                        )
                        Label(
                            if (loadingRoute) "$badge · 算路中…"
                            else if (activeRoute != null) "$badge · 当日$modeLabel ${activeRoute.totalDurationMinutes}分钟"
                            else badge,
                            12,
                            Ink,
                            true,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Tool(Icons.Rounded.MyLocation, "聚焦路线", Color.White.copy(.96f)) {
                        visibleMapStops.firstOrNull()?.let { st ->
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
                AnimatedVisibility(visible = sheetLevel >= 1) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = plan.title,
                            onValueChange = rename,
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            textStyle = MaterialTheme.typography.titleMedium,
                        )
                        val audit = preview.audit
                        Box(
                            Modifier.clip(CircleShape)
                                .background(if ((audit?.hardCount ?: 0) > 0) Peach else Mint)
                                .clickable { expandInsights = !expandInsights }
                                .padding(horizontal = 11.dp, vertical = 9.dp)
                        ) {
                            Label(
                                if (auditing) "复检…" else "顺畅度 ${audit?.score ?: 100}分",
                                13,
                                if ((audit?.hardCount ?: 0) > 0) Red else Pine,
                                true,
                            )
                        }
                    }
                }
                // Clean Day Tabs (全程 / DAY 1 / DAY 2 / ... / 待计划)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    tabLabels.forEachIndexed { i, label ->
                        Column(
                            Modifier.clickable {
                                activeTab = i
                                if (sheetLevel == 0) sheetLevel = 1
                            }.padding(top = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Label(label, 14, if (i == activeTab) Ink else Gray, i == activeTab)
                            Spacer(Modifier.height(6.dp))
                            Spacer(
                                Modifier.size(22.dp, 3.dp)
                                    .background(if (i == activeTab) Pine else Color.Transparent, CircleShape)
                            )
                        }
                    }
                }
                HorizontalDivider(color = Hairline)
            }
        },
        sheetBody = { extraBottomPadding ->
            if (sheetLevel >= 1) {
                Column(
                    Modifier.fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                        .padding(bottom = extraBottomPadding + 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                        // Smart Distance Warning Banner across the preview (1-tap auto-fix!)
                        if (totalTransportWarnings > 0) {
                            Row(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Peach)
                                    .clickable(onClick = onSmartOptimizeTransport)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Rounded.TipsAndUpdates, null, Modifier.size(18.dp), Red)
                                Label(
                                    "有 $totalTransportWarnings 段路程对「$modeLabel」过远，建议智能换乘",
                                    12,
                                    Red,
                                    true,
                                    Modifier.weight(1f),
                                )
                                Tag("一键优化", Color.White, Red)
                            }
                        }

                        // Compact Expandable Audit & Quantified Metrics Strip
                        val audit = preview.audit
                        val ob = preview.objectiveBreakdown
                        if (ob != null || hasFixableIssue || expandInsights) {
                            Column(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if ((audit?.hardCount ?: 0) > 0) Peach else Wash)
                                    .clickable { expandInsights = !expandInsights }
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Label(
                                        if (ob != null) "约 ¥${ob.estimatedCostPerDayCny}/天 · 日均 ~${ob.estimatedStepsPerDay} 步 · 全程在途 ${ob.totalTravelMin} 分钟"
                                        else audit?.summary.orEmpty(),
                                        12,
                                        Pine,
                                        true,
                                        Modifier.weight(1f),
                                        1,
                                    )
                                    Icon(
                                        if (expandInsights) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        null,
                                        Modifier.size(18.dp),
                                        Pine,
                                    )
                                }
                                if (hasFixableIssue) {
                                    Action(
                                        if ((audit?.hardCount ?: 0) > 0) "一键重排修复硬伤" else "自动补齐顺路美食",
                                        Modifier.fillMaxWidth(),
                                        Color.White,
                                        action = onAutoRepair,
                                    )
                                }
                                AnimatedVisibility(visible = expandInsights) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (ob != null) Label(ob.budgetStatus, 12, Pine, true)
                                        audit?.issues?.forEach { iss ->
                                            Label("• ${iss.title}", 12, if (iss.severity == "HARD") Red else Ink)
                                        }
                                        if (preview.verifiedSources.isNotEmpty()) {
                                            HorizontalDivider(color = Hairline)
                                            preview.verifiedSources.forEach { src -> Label("• $src", 11, Gray) }
                                        }
                                    }
                                }
                            }
                        }

                        if (preview.added.isNotEmpty()) {
                            Row(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Mint.copy(.65f))
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Label("已补入推荐：${preview.added.joinToString("、")}", 12, Pine, modifier = Modifier.weight(1f), lines = 2)
                                TextButton(onClick = adjust) { Text("自选") }
                            }
                        }

                        // Render either Unplanned Pool tab OR Filtered Days (all days if tab==0, single day if tab in 1..days)
                        if (activeTab == plan.days + 1 && poolStops.isNotEmpty()) {
                            poolStops.forEach { stop ->
                                var addMenu by remember(stop.name) { mutableStateOf(false) }
                                Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp), color = Wash.copy(.55f)) {
                                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Label(stop.name, 14, Ink, true, lines = 1)
                                            Label(stop.address.ifBlank { stop.city }, 12, Gray, lines = 1)
                                        }
                                        Box {
                                            TextButton(onClick = { addMenu = true }) { Text("排入某天") }
                                            DropdownMenu(addMenu, { addMenu = false }) {
                                                repeat(plan.days) { dIdx ->
                                                    DropdownMenuItem(
                                                        text = { Text("加入第 ${dIdx + 1} 天") },
                                                        onClick = {
                                                            addMenu = false
                                                            onPromoteFromPool(stop, dIdx)
                                                        },
                                                    )
                                                }
                                                DropdownMenuItem(
                                                    text = { Text("移除备选", color = Red) },
                                                    onClick = {
                                                        addMenu = false
                                                        onRemoveStop(stop)
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            val daysToShow =
                                if (activeTab in 1..plan.days) listOf(activeTab - 1)
                                else (0 until plan.days).toList()
                            daysToShow.forEach { day ->
                                val stops = plan.stopsForDay(day)
                                val dayRoute = s.routeCache[s.routeKey(stops, settings.mode)]
                                val dayTransfer = preview.intercityTransfers[day + 1]
                                val dayHotel = settings.dayHotels[day + 1] ?: settings.hotelAnchor
                                val dayColor = Color(DayPinColors[day % DayPinColors.size])

                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Box(
                                            Modifier.clip(RoundedCornerShape(8.dp))
                                                .background(dayColor)
                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                        ) {
                                            Label("DAY ${day + 1}", 11, Color.White, true)
                                        }
                                        Label(tripDate(settings.departure, "M月d日 E", day), 15, Ink, true, Modifier.weight(1f))
                                        Label("${stops.size} 站", 12, Gray)
                                    }
                                    if (dayTransfer != null) {
                                        Row(
                                            Modifier.fillMaxWidth()
                                                .clip(RoundedCornerShape(11.dp))
                                                .background(Sky)
                                                .padding(horizontal = 10.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Icon(Icons.Rounded.Train, null, Modifier.size(15.dp), Pine)
                                            Label(
                                                "${dayTransfer.fromCity} → ${dayTransfer.toCity} · ${dayTransfer.modeLabel} 约 ${dayTransfer.durationMin} 分钟",
                                                12,
                                                Pine,
                                                true,
                                            )
                                        }
                                    }
                                    if (dayHotel != null) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                            Icon(Icons.Rounded.Hotel, null, Modifier.size(13.dp), Gray)
                                            Label("本日酒店：${dayHotel.name}", 11, Gray, lines = 1)
                                        }
                                    }
                                    if (stops.isEmpty()) Label("当天暂无安排", 13, Gray)
                                    stops.forEachIndexed { idx, stop ->
                                        if (idx > 0) {
                                            val prev = stops[idx - 1]
                                            LegTransportConnector(
                                                origin = prev,
                                                dest = stop,
                                                defaultMode = settings.mode,
                                                cachedLeg = dayRoute?.legs?.getOrNull(idx - 1),
                                            ) {
                                                editingLeg = prev to stop
                                            }
                                        }
                                        var menuOpen by remember(day, stop.name) { mutableStateOf(false) }
                                        val isFocused = stop.name == focusedStopName
                                        Row(
                                            modifier =
                                                Modifier.fillMaxWidth()
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(if (isFocused) Mint.copy(.6f) else Wash.copy(.5f))
                                                    .clickable {
                                                        focusedStopName = stop.name
                                                        activeTab = day + 1
                                                        focusTarget = LatLng(stop.lat, stop.lng)
                                                        focusToken++
                                                        if (sheetLevel == 2) sheetLevel = 1
                                                    }
                                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            Column(Modifier.width(42.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                                Label(stop.startTime.ifBlank { "待定" }, 13, Pine, true)
                                                Label("${stop.durationMin}m", 10, Gray)
                                            }
                                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Label(stop.name, 14, Ink, true, lines = 1)
                                                Label(
                                                    (if (stop.isMeal) "美食" else if (stop.isIndoor) "室内" else "景点") +
                                                        if (stop.tip.isNotBlank()) " · ${stop.tip}" else "",
                                                    11,
                                                    Gray,
                                                    lines = 1,
                                                )
                                            }
                                            if (stops.size > 1) {
                                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                    if (idx > 0) {
                                                        Icon(
                                                            Icons.Rounded.KeyboardArrowUp,
                                                            "上移",
                                                            Modifier.size(19.dp).clickable { onReorderInDay(day, idx, idx - 1) },
                                                            Pine,
                                                        )
                                                    }
                                                    if (idx < stops.lastIndex) {
                                                        Icon(
                                                            Icons.Rounded.KeyboardArrowDown,
                                                            "下移",
                                                            Modifier.size(19.dp).clickable { onReorderInDay(day, idx, idx + 1) },
                                                            Pine,
                                                        )
                                                    }
                                                }
                                            }
                                            Box {
                                                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(28.dp)) {
                                                    Icon(Icons.Rounded.MoreVert, "更多", Modifier.size(17.dp), Gray)
                                                }
                                                DropdownMenu(menuOpen, { menuOpen = false }) {
                                                    (0 until plan.days).filter { it != day }.forEach { targetD ->
                                                        DropdownMenuItem(
                                                            text = { Text("移到第 ${targetD + 1} 天") },
                                                            onClick = {
                                                                menuOpen = false
                                                                onMoveToDay(stop, targetD)
                                                            },
                                                        )
                                                    }
                                                    DropdownMenuItem(
                                                        text = { Text("暂存到待计划池") },
                                                        onClick = {
                                                            menuOpen = false
                                                            onMoveToPool(stop)
                                                        },
                                                    )
                                                    if (scheduledStops.size > 1) {
                                                        DropdownMenuItem(
                                                            text = { Text("移除", color = Red) },
                                                            onClick = {
                                                                menuOpen = false
                                                                onRemoveStop(stop)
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
                    }
                }
        },
    )

    // Per-Leg Smart Transport Selector Sheet directly inside Preview!
    editingLeg?.let { (origin, dest) ->
        TransportModeSheet(
            origin = origin,
            dest = dest,
            currentMode = dest.legMode.ifBlank { settings.mode },
            onDismiss = { editingLeg = null },
            onSelectMode = { chosen ->
                onUpdateLegMode(dest.name, chosen)
                editingLeg = null
            },
        )
    }
}

@Composable
internal fun ProgressOverlay(liveSteps: List<String>, isSaving: Boolean) {
    val shownSteps =
        if (liveSteps.isNotEmpty()) liveSteps
        else if (isSaving) listOf("保存日程与待计划池到云端")
        else listOf("连接云端多约束排程引擎…")
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(.28f)).clickable {},
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(.84f),
            shape = RoundedCornerShape(22.dp),
            color = Color.White,
            shadowElevation = 8.dp,
        ) {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = Pine, strokeWidth = 2.5.dp)
                    Label(if (isSaving) "正在保存行程…" else "正在多约束智能排程…", 16, Pine, true)
                }
                shownSteps.forEachIndexed { idx, text ->
                    val active = idx == shownSteps.lastIndex
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            if (active) Icons.Rounded.Sync else Icons.Rounded.CheckCircle,
                            null,
                            Modifier.size(15.dp),
                            if (active) Pine else Leaf,
                        )
                        Label(text, 13, if (active) Ink else Gray, active)
                    }
                }
            }
        }
    }
}

@Composable
internal fun CustomSpotDialog(
    city: String,
    fallbackLat: Double,
    fallbackLng: Double,
    onDismiss: () -> Unit,
    onAdd: (PlanStop) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var kind by remember { mutableIntStateOf(0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("自定义打点（$city）") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Label("适合搜不到的私房小店、朋友家或民宿集合点。", 12, Gray)
                Field("地点名称（必填）", name) { name = it.take(30) }
                Field("地址或位置备注（选填）", address) { address = it.take(60) }
                TripSegments(listOf("景点", "美食", "室内/民宿"), kind) { kind = it }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.trim().isNotBlank(),
                onClick = {
                    onAdd(
                        PlanStop(
                            name = name.trim(),
                            city = city,
                            address = address.trim().ifBlank { "$city · 自定义地点" },
                            lat = fallbackLat,
                            lng = fallbackLng,
                            coverKey = if (kind == 1) "spot_roujiamo" else if (kind == 2) "art_cafe" else "art_coast",
                            isMeal = kind == 1,
                            isIndoor = kind == 2,
                            tip = "用户自定义打点",
                        )
                    )
                },
            ) {
                Text("加入清单")
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}
