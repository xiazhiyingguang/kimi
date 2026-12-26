package com.wanderpop.app.ui.buddy

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.tencent.tencentmap.mapsdk.maps.model.LatLng
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Composable
fun PlanMenu(s: Studio) {
    val d = s.data
    val modes = listOf("AI 多约束智能排程", "导入攻略截图 / 文本查硬伤", "从已收藏地点排路线")
    when (s.sheet) {
        "创建计划" -> {
            Label("创建我的出行计划", 23, bold = true)
            modes.forEachIndexed { i, t ->
                Option(
                    t,
                    listOf(Icons.Rounded.AutoAwesome, Icons.Rounded.Photo, Icons.Rounded.Bookmark)[
                        i],
                    tones[i],
                ) {
                    s.sheet = t
                }
            }
        }
        "加入计划" -> {
            val entry = s.draftEntry ?: s.draftStop?.let { places.getOrNull(it) } ?: return
            val newStop =
                PlanStop(
                    name = entry.place,
                    city = entry.city,
                    address = entry.address,
                    lat = entry.lat,
                    lng = entry.lng,
                    coverKey = entry.coverKey.ifBlank { keyForDrawable(entry.image) },
                    dayIndex = 1,
                )
            Label("将${entry.place}加入…", 20, bold = true)
            d.plans.forEach { p ->
                Option(p.title, Icons.Rounded.Map) {
                    val curStops = p.resolvedStops()
                    val exists = curStops.any { it.name == newStop.name }
                    if (!exists) {
                        val updated =
                            p.copy(
                                stopDetails = curStops + newStop,
                                stopPlaces = (curStops + newStop).map { it.name },
                            )
                        s.savePlanToCloud(updated)
                        s.auditCurrentPlan(updated, silent = true)
                    }
                    s.draftStop = null
                    s.draftEntry = null
                    s.sheet = ""
                    s.hint(if (exists) "已在计划中" else "已加入计划并同步云端")
                }
            }
            Action("创建新计划") { s.sheet = modes.first() }
        }
        else -> {
            val mode = modes.indexOf(s.sheet).coerceAtLeast(0)
            val seedEntry = s.draftEntry ?: s.draftStop?.let { places.getOrNull(it) }
            var input by remember { mutableStateOf("") }
            var city by remember { mutableStateOf(seedEntry?.city ?: "西安") }
            var dayChoice by remember { mutableIntStateOf(1) } // 0->1天, 1->2天, 2->3天
            var files by remember { mutableStateOf(emptyList<String>()) }
            var customPois by remember { mutableStateOf<List<PlanStop>>(emptyList()) }
            var showPoiPicker by remember { mutableStateOf(false) }
            val pick = Picker(s) { files = it }
            val allEntries = s.exploreEntries()
            val cities =
                allEntries.map { it.city }.distinct().ifEmpty { places.map { it.city }.distinct() }
            var chosen by remember { mutableStateOf(d.saved) }
            val activeFlags = d.flags.filterValues { it }.keys.toList()

            Label(s.sheet, 20, bold = true)
            if (activeFlags.isNotEmpty()) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    activeFlags.forEach { fl -> Tag("约束：$fl", Mint, Leaf) }
                }
            }
            if (mode == 2) {
                allEntries
                    .filter { it.id in d.saved || it.place in d.saved }
                    .forEach { e ->
                        SwitchRow("${e.place} · ${e.city}", e.id in chosen) {
                            chosen = chosen.flip(e.id)
                        }
                    }
                if (d.saved.isEmpty()) Label("先到探索收藏喜欢的地点吧")
            } else {
                Choices(cities, cities.indexOf(city).coerceAtLeast(0)) { city = cities[it] }
                Choices(listOf("1 天", "2 天", "3 天"), dayChoice) { dayChoice = it }
                Field(if (mode == 1) "粘贴攻略文本（自动识别地点并体检排程）" else "想怎么玩？（可填景点名或节奏）", input, true) {
                    input = it
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Action("＋ 搜索全国地点", bg = Mint) { showPoiPicker = true }
                    if (mode == 1) Action("选择攻略截图", bg = Sky, action = pick)
                }
                if (customPois.isNotEmpty()) {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        customPois.forEach { sp -> Tag("📍 ${sp.name}", Mint, Leaf) }
                    }
                }
                if (mode == 1) {
                    Images(files)
                    Tag("已接入 DeepSeek 攻略解析 + 腾讯真坐标 + M7 行程体检判官", Mint, Leaf)
                }
            }
            if (showPoiPicker) {
                PoiSearchDialog(
                    cityHint = city,
                    userLat = s.userLat,
                    userLng = s.userLng,
                    title = "添加全国真实站点到计划",
                    onDismiss = { showPoiPicker = false },
                    onSelect = { poi ->
                        if (poi.city.isNotBlank()) city = poi.city
                        val sp =
                            PlanStop(
                                poi.title,
                                poi.city.ifBlank { city },
                                poi.address,
                                poi.lat,
                                poi.lng,
                                "art_xian",
                            )
                        if (customPois.none { it.name == sp.name }) customPois = customPois + sp
                    },
                )
            }
            Action(
                when {
                    s.plannerBusy && mode == 1 -> "DeepSeek 正在解析攻略并查硬伤…"
                    s.plannerBusy -> "正在多约束智能排程…"
                    mode == 1 -> "DeepSeek 解析攻略并查硬伤"
                    else -> "智能排程并生成体检报告"
                },
                Modifier.fillMaxWidth(),
                bg = if (s.plannerBusy) Fog else Lime,
            ) {
                if (s.plannerBusy) return@Action
                if (mode == 1 && input.isNotBlank()) {
                    s.parseGuideAndBuildPlan(input, city) { created ->
                        if (s.stack.lastOrNull() == "对话")
                            s.sendCloudMessage("我用 DeepSeek 解析了一份攻略并完成体检：${created.title}", planRef = created.id)
                        s.draftStop = null
                        s.draftEntry = null
                        s.open("行程详情")
                    }
                    return@Action
                }
                val chosenStops: List<PlanStop> =
                    if (mode == 2) {
                        allEntries
                            .filter { it.id in chosen || it.place in chosen }
                            .map {
                                PlanStop(
                                    it.place,
                                    it.city,
                                    it.address,
                                    it.lat,
                                    it.lng,
                                    it.coverKey.ifBlank { keyForDrawable(it.image) },
                                )
                            }
                    } else {
                        val seeded =
                            seedEntry?.let {
                                listOf(
                                    PlanStop(
                                        it.place,
                                        it.city,
                                        it.address,
                                        it.lat,
                                        it.lng,
                                        it.coverKey.ifBlank { keyForDrawable(it.image) },
                                    )
                                )
                            }.orEmpty()
                        val mentioned =
                            allEntries
                                .filter { input.contains(it.place) }
                                .map {
                                    PlanStop(
                                        it.place,
                                        it.city,
                                        it.address,
                                        it.lat,
                                        it.lng,
                                        it.coverKey.ifBlank { keyForDrawable(it.image) },
                                    )
                                }
                        val cityDefaults =
                            allEntries
                                .filter { it.city == city }
                                .map {
                                    PlanStop(
                                        it.place,
                                        it.city,
                                        it.address,
                                        it.lat,
                                        it.lng,
                                        it.coverKey.ifBlank { keyForDrawable(it.image) },
                                    )
                                }
                        (seeded + customPois + mentioned + cityDefaults)
                            .distinctBy { it.name }
                            .take(8)
                    }
                if (chosenStops.isEmpty()) {
                    s.hint("请先选择至少一个地点")
                    return@Action
                }
                val targetCity = chosenStops.first().city.ifBlank { city }
                val days = if (mode == 2) (if (chosenStops.size > 3) 2 else 1) else (dayChoice + 1)
                val cal = Calendar.getInstance()
                val format = SimpleDateFormat("MM.dd", Locale.CHINA)
                cal.add(Calendar.DATE, 1)
                val start = format.format(cal.time)
                cal.add(Calendar.DATE, days - 1)
                val datesStr = start + " — " + format.format(cal.time)
                val titleStr =
                    targetCity + " · " + input.take(12).ifBlank { "智能慢游${days}日" }

                s.generateSmartPlan(
                    title = titleStr,
                    city = targetCity,
                    days = days,
                    dates = datesStr,
                    candidateStops = chosenStops,
                    autoFill = mode != 2,
                ) { created, _ ->
                    if (s.stack.lastOrNull() == "对话")
                        s.sendCloudMessage("我建了一个智能排程计划：${created.title}", planRef = created.id)
                    s.draftStop = null
                    s.draftEntry = null
                    s.open("行程详情")
                }
            }
        }
    }
}

@Composable
fun Route(s: Studio) {
    val d = s.data
    val p = d.plans.getOrNull(s.plan) ?: return
    val allStops = remember(p) { p.resolvedStops() }
    var day by remember { mutableIntStateOf(0) }
    var view by remember { mutableIntStateOf(0) }
    var travelModeIdx by remember {
        mutableIntStateOf(s.data.prefs["交通"]?.toInt()?.coerceIn(0, 2) ?: 0)
    }
    val modeKeys = listOf("walking", "transit", "driving")
    val modeLabels = listOf("步行", "公交", "驾车")
    val activeMode = modeKeys[travelModeIdx]

    var adjust by remember { mutableStateOf(false) }
    var showAudit by remember { mutableStateOf(false) }
    var showAddPoi by remember { mutableStateOf(false) }
    var scenarioIdx by remember { mutableIntStateOf(0) }
    val scenarioKeys = listOf("rain", "closed_or_queue", "delay", "add_stop")
    val scenarioLabels = listOf("暴雨切室内", "闭馆/排队", "延误90m", "临时加点")
    var repairPreview by remember { mutableStateOf<PlannerRepairResp?>(null) }
    var repairError by remember { mutableStateOf("") }
    var previous by remember { mutableStateOf<Plan?>(null) }

    val safeDay = day.coerceIn(0, (p.days - 1).coerceAtLeast(0))
    val dayStops = remember(p, safeDay) { p.stopsForDay(safeDay) }
    val routeKey = s.routeKey(dayStops, activeMode)
    val dayRoute = s.routeCache[routeKey]
    val loadingRoute = s.routeLoadingKey == routeKey
    val audit = s.planAudits[p.id]

    LaunchedEffect(routeKey) {
        if (dayStops.size >= 2) {
            s.loadDayRoute(dayStops, activeMode)
        }
    }

    LaunchedEffect(p.id, allStops, activeMode) {
        s.auditCurrentPlan(p, silent = true)
    }

    // Load live M7.3 preview whenever the local repair dialog opens or scenario changes
    LaunchedEffect(adjust, scenarioIdx, safeDay, p) {
        if (adjust) {
            repairPreview = null
            repairError = ""
            s.previewRepairDay(
                plan = p,
                targetDay = safeDay + 1,
                scenario = scenarioKeys[scenarioIdx],
                delayMinutes = 90,
            ) { res ->
                res.onSuccess { repairPreview = it }
                    .onFailure { repairError = it.message ?: "局部修复计算失败" }
            }
        }
    }

    fun replace(plan: Plan) {
        s.savePlanToCloud(plan)
    }

    Column {
        Bar(p.title, s::back) {
            Tool(Icons.AutoMirrored.Rounded.FactCheck, "行程体检判官") {
                showAudit = true
                s.auditCurrentPlan(p, silent = false)
            }
            Tool(Icons.Rounded.AddLocationAlt, "添加真实地点") { showAddPoi = true }
        }
        Column(
            Modifier.padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Choices(listOf("时间轴列表", "地图路线"), view) { view = it }
                Choices(modeLabels, travelModeIdx) { travelModeIdx = it }
            }
            Choices(List(p.days.coerceAtLeast(1)) { "第 ${it + 1} 天" }, safeDay) { day = it }

            // M7.2 Live Audit Banner
            val hasHard = (audit?.hardCount ?: 0) > 0
            val auditBg = if (hasHard) Peach else if (audit != null) Mint else Fog
            val auditFg = if (hasHard) Red else if (audit != null) Leaf else Gray
            Surface(
                shape = Round,
                color = auditBg,
                modifier = Modifier.fillMaxWidth().clickable { showAudit = true },
            ) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val headline =
                            when {
                                audit == null -> "行程体检判官 · 检测中…"
                                audit.hardCount > 0 ->
                                    "行程体检 ${audit.score} 分 · 发现 ${audit.hardCount} 处硬伤 / ${audit.warnCount} 处提醒"
                                audit.warnCount > 0 ->
                                    "行程体检 ${audit.score} 分 · 无硬伤（${audit.warnCount} 处优化建议）"
                                else -> "行程体检 ${audit.score} 分 · 全部约束合规 ✓"
                            }
                        Label(headline, 13, auditFg, true)
                        if (audit != null && audit.summary.isNotBlank()) {
                            Label(audit.summary, 11, Ink, lines = 1)
                        }
                    }
                    Label("详情 ›", 12, auditFg, true)
                }
            }

            if (s.lastRepairBanner.isNotBlank()) {
                Label(s.lastRepairBanner, 11, Leaf, true, lines = 2)
            }

            val routeSummary =
                when {
                    dayStops.size < 2 -> "${p.dates} · 第 ${safeDay + 1} 天 · ${dayStops.size} 站"
                    loadingRoute -> "${p.dates} · 正在调用腾讯位置服务实时算路…"
                    dayRoute != null -> {
                        val dist = formatDistanceMeters(dayRoute.totalDistanceMeters)
                        val cachedTag =
                            if (dayRoute.legs.any { it.fromCache }) " · 7天共享缓存" else " · 腾讯实时算路"
                        "${p.dates} · ${modeLabels[travelModeIdx]} $dist · 约 ${dayRoute.totalDurationMinutes} 分钟$cachedTag"
                    }
                    else -> "${p.dates} · ${dayStops.size} 站"
                }
            Label(routeSummary, 12, if (dayRoute != null) Leaf else Gray, dayRoute != null)
        }

        if (view == 1) {
            val mapEntries =
                dayStops.map { st ->
                    Entry(
                        title = st.name,
                        place = st.name,
                        image = drawableForKey(st.coverKey),
                        author = d.user,
                        tag = st.city,
                        lat = st.lat,
                        lng = st.lng,
                        city = st.city,
                        body = st.address,
                        id = st.name,
                        address = st.address,
                    )
                }
            val roadPolyline =
                remember(dayRoute) {
                    dayRoute?.combinedPolyline
                        ?.mapNotNull { pt -> if (pt.size >= 2) LatLng(pt[0], pt[1]) else null }
                        .orEmpty()
                }
            Box(Modifier.weight(1f).padding(14.dp)) {
                key(safeDay, activeMode, dayStops.size) {
                    TravelMap(
                        s = s,
                        items = mapEntries,
                        selected = null,
                        route = true,
                        routePolyline = roadPolyline,
                    ) { clicked -> clicked?.let(s::read) }
                }
            }
        } else {
            Body(Modifier.weight(1f)) {
                dayStops.forEachIndexed { i, st ->
                    if (i > 0) {
                        val leg = dayRoute?.legs?.getOrNull(i - 1)
                        val legText =
                            when {
                                leg != null && leg.summary.isNotBlank() -> "    ┆   ${leg.summary}"
                                leg != null ->
                                    "    ┆   ${modeLabels[travelModeIdx]} ${formatDistanceMeters(leg.distanceMeters)} · 约 ${leg.durationMinutes} 分钟"
                                loadingRoute -> "    ┆   正在计算真实路网耗时…"
                                else -> {
                                    val prev = dayStops[i - 1]
                                    val straight =
                                        formatDistanceMeters(
                                            haversineMeters(prev.lat, prev.lng, st.lat, st.lng)
                                        )
                                    "    ┆   直线约 $straight"
                                }
                            }
                        Label(legText, 12, if (leg != null) Leaf else Gray, leg != null)
                    }
                    val stopIssue =
                        audit?.issues?.firstOrNull {
                            it.day == safeDay + 1 &&
                                (it.stopName == st.name || st.name.contains(it.stopName))
                        }
                    val timeSlot =
                        if (st.startTime.isNotBlank() && st.endTime.isNotBlank())
                            "${st.startTime} – ${st.endTime}"
                        else "${10 + i * 2}:00 – ${11 + i * 2}:30"
                    Panel {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Photo(drawableForKey(st.coverKey), Modifier.size(74.dp).clip(Round))
                            Column(
                                Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Label(timeSlot, 13, Gray, bold = true)
                                Label(st.name, 17, bold = true)
                                if (st.address.isNotBlank())
                                    Label(st.address, 12, Gray, lines = 1)
                                Row(
                                    Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (stopIssue != null) {
                                        Tag(
                                            stopIssue.title,
                                            if (stopIssue.severity == "HARD") Peach else Fog,
                                            if (stopIssue.severity == "HARD") Red else Ink,
                                        )
                                    } else {
                                        if (st.isIndoor) Tag("室内避雨", Mint, Leaf)
                                        if (st.isMeal) Tag("顺路美食", Sky, Ink)
                                        if (!st.isIndoor && !st.isMeal) Tag("合规时段", Mint, Leaf)
                                    }
                                }
                                if (st.tip.isNotBlank()) {
                                    Label("💡 ${st.tip}", 11, Gray, lines = 2)
                                }
                            }
                        }
                    }
                }
            }
        }

        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            previous?.let { old ->
                Action("撤销", bg = Fog) {
                    replace(old)
                    previous = null
                    s.auditCurrentPlan(old, silent = true)
                }
            }
            Action("体检", bg = if ((audit?.hardCount ?: 0) > 0) Peach else Sky) {
                showAudit = true
                s.auditCurrentPlan(p, silent = false)
            }
            Action("行中突发调整", Modifier.weight(1f)) { adjust = true }
        }
    }

    // Add real nationwide POI via M5 LBS + M7.3 local add_stop
    if (showAddPoi) {
        PoiSearchDialog(
            cityHint = allStops.firstOrNull()?.city ?: s.detectedCity.ifBlank { "西安" },
            userLat = s.userLat,
            userLng = s.userLng,
            title = "搜索并智能插入第 ${safeDay + 1} 天行程",
            onDismiss = { showAddPoi = false },
            onSelect = { poi ->
                val added =
                    PlanStop(
                        poi.title,
                        poi.city.ifBlank { "西安" },
                        poi.address,
                        poi.lat,
                        poi.lng,
                        "art_xian",
                        dayIndex = safeDay + 1,
                    )
                previous = p
                s.previewRepairDay(
                    plan = p,
                    targetDay = safeDay + 1,
                    scenario = "add_stop",
                    newStop = added,
                ) { res ->
                    res.onSuccess { rep -> s.applyRepairResult(p, rep) }
                        .onFailure {
                            val nextStops = allStops + added
                            replace(p.copy(stopDetails = nextStops, stopPlaces = nextStops.map { it.name }))
                        }
                }
            },
        )
    }

    // M7.2 Explainable Audit Sheet Dialog
    if (showAudit) {
        AlertDialog(
            onDismissRequest = { showAudit = false },
            title = {
                Text(
                    if (audit != null) "行程体检判官 · ${audit.score} 分（${audit.grade}）"
                    else "行程体检判官"
                )
            },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (audit == null) {
                        Label("正在校验开放时间、闭馆日、亮灯时段与个人雷区…", 13, Gray)
                    } else {
                        Label(audit.summary, 13, if (audit.hardCount > 0) Red else Leaf, true)
                        if (audit.issues.isEmpty()) {
                            Tag("✓ 零硬伤 · 可放心出发", Mint, Leaf)
                        } else {
                            audit.issues.forEach { iss ->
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
                        previous = p
                        showAudit = false
                        s.smartReschedulePlan(p)
                    },
                    enabled = !s.plannerBusy,
                ) {
                    Text(if (s.plannerBusy) "重排中…" else "一键智能重排修复")
                }
            },
            dismissButton = { TextButton({ showAudit = false }) { Text("关闭") } },
        )
    }

    // M7.3 Millisecond Local Repair Dialog (locks all unaffected days 100%)
    if (adjust && dayStops.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { adjust = false },
            title = { Text("行中突发调整 · 仅重算第 ${safeDay + 1} 天") },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Choices(scenarioLabels, scenarioIdx) { scenarioIdx = it }
                    when {
                        s.plannerBusy && repairPreview == null -> {
                            Label("正在毫秒级局部重算第 ${safeDay + 1} 天（锁定其余天数）…", 13, Gray)
                        }
                        repairError.isNotBlank() -> {
                            Label(repairError, 13, Red)
                        }
                        repairPreview != null -> {
                            val rep = repairPreview!!
                            val df = rep.diff
                            val lockLabel =
                                if (df != null && df.lockedDays.isNotEmpty())
                                    "⚡ ${rep.elapsedMs} ms · 第 ${df.lockedDays.joinToString("、")} 天 100% 锁定未动"
                                else "⚡ ${rep.elapsedMs} ms · 单日局部重排完成"
                            Tag(lockLabel, Mint, Leaf)
                            if (df != null) {
                                Label(df.summary, 13, Ink, true)
                                if (df.removed.isNotEmpty()) {
                                    Label("移除：${df.removed.joinToString("、")}", 12, Red)
                                }
                                if (df.added.isNotEmpty()) {
                                    Label("新增：${df.added.joinToString("、")}", 12, Leaf, true)
                                }
                                if (df.timeShifted.isNotEmpty()) {
                                    df.timeShifted.take(4).forEach { sh ->
                                        Label("顺延：${sh.name}  ${sh.from} → ${sh.to}", 12, Gray)
                                    }
                                }
                            }
                            rep.audit?.let { nextAud ->
                                val prevScore = audit?.score ?: 100
                                Label(
                                    "修复后体检分：$prevScore → ${nextAud.score} 分（${nextAud.grade}）",
                                    12,
                                    if (nextAud.hardCount == 0) Leaf else Red,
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
                        previous = p
                        s.applyRepairResult(p, rep)
                        adjust = false
                    },
                    enabled = repairPreview != null && !s.plannerBusy,
                ) {
                    Text("应用局部修复")
                }
            },
            dismissButton = { TextButton({ adjust = false }) { Text("取消") } },
        )
    }
}
