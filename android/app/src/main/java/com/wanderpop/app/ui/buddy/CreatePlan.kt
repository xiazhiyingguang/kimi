package com.wanderpop.app.ui.buddy

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val DraftSaver =
    Saver<TripDraft, String>(
        save = { Json.encodeToString(it) },
        restore = { Json.decodeFromString<TripDraft>(it) },
    )
private val PreviewSaver =
    Saver<TripPreview?, String>(
        save = { it?.let { value -> Json.encodeToString(value) } },
        restore = { Json.decodeFromString<TripPreview>(it) },
    )

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreatePlan(s: Studio) {
    val context = LocalContext.current
    val initial = remember { initialTrip(s) }
    var draft by rememberSaveable(stateSaver = DraftSaver) { mutableStateOf(initial) }
    var cityConfirmed by rememberSaveable { mutableStateOf(initial.active.isNotEmpty()) }
    var preview by
        rememberSaveable(stateSaver = PreviewSaver) { mutableStateOf<TripPreview?>(null) }
    var sheet by rememberSaveable { mutableStateOf("") }
    var showHotSpotsSheet by remember { mutableStateOf(false) }
    var showDateSheet by remember { mutableStateOf(false) }
    var showAdvancedScheduleSheet by remember { mutableStateOf(false) }
    var showPrefSheet by remember { mutableStateOf(false) }
    var showSearchPlaceSheet by remember { mutableStateOf(false) }
    var showHotelSearchForDay by remember { mutableStateOf<Int?>(null) }
    var showCustomSpot by remember { mutableStateOf(false) }
    var showWorkshop by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var auditingPreview by remember { mutableStateOf(false) }
    var liveSolverSteps by remember { mutableStateOf<List<String>>(emptyList()) }
    var remoteSuggestions by remember { mutableStateOf<List<PlanStop>>(emptyList()) }
    var bookingBusy by remember { mutableStateOf(false) }
    var bookingStatus by remember { mutableStateOf("") }

    val scope = rememberCoroutineScope()
    val entries = s.exploreEntries()
    val saved = s.allKnownEntries().filter { it.id in s.data.saved || it.place in s.data.saved }
    val city = draft.city
    val theme = draft.settings.theme

    val pickBookingScreenshot =
        Picker(s, 1) { files ->
            if (files.isEmpty()) return@Picker
            bookingBusy = true
            bookingStatus = "正在本机离线识别订单截图文字…"
            scope.launch {
                val ocrText = runCatching { readGuide(context, files) }.getOrNull().orEmpty()
                if (ocrText.isBlank()) {
                    bookingStatus = "未识别到清晰订单文字，请换一张清晰截图"
                    bookingBusy = false
                    return@launch
                }
                bookingStatus = "正在提取日期、精确时刻与酒店…"
                SupabaseStore.parseBookingScreenshotText(ocrText, draft.city)
                    .onSuccess { b ->
                        val depMs = parseDateMillis(b.departureDate)
                        val retMs = parseDateMillis(b.returnDate)
                        val parsedDays =
                            if (depMs != null && retMs != null && retMs >= depMs) {
                                (((retMs - depMs) / 86_400_000L).toInt() + 1).coerceIn(1, 10)
                            } else draft.days
                        val nextSettings =
                            draft.settings.copy(
                                departure = depMs ?: draft.settings.departure,
                                firstDayStartExact = b.arrivalTime.ifBlank { draft.settings.firstDayStartExact },
                                lastDayEndExact = b.departureTime.ifBlank { draft.settings.lastDayEndExact },
                                hotelAnchor = b.hotelAnchor ?: draft.settings.hotelAnchor,
                            )
                        draft =
                            draft.copy(
                                city = b.city.cityName().ifBlank { draft.city },
                                days = parsedDays,
                                settings = nextSettings,
                            )
                        bookingStatus = b.summary
                        s.hint("已从订单截图自动填入出行锚点")
                    }
                    .onFailure { err ->
                        bookingStatus = "识别失败：${err.message ?: "请稍后重试"}"
                    }
                bookingBusy = false
            }
        }

    val local =
        remember(entries, city) {
            entries
                .sortedByDescending { it.likes }
                .filter { it.city.cityName() == city && it.place.isNotBlank() }
                .map { it.asTripStop() }
                .distinctBy { it.name }
        }
    val savedInCity =
        remember(saved, city, draft.active) {
            val activeNames = draft.active.map { it.name }.toSet()
            saved
                .filter { it.city.cityName() == city && it.place.isNotBlank() && it.place !in activeNames }
                .map { it.asTripStop() }
                .distinctBy { it.name }
        }

    LaunchedEffect(city, theme) {
        remoteSuggestions = emptyList()
        val cat =
            when (theme) {
                "美食" -> "food"
                "人文" -> "indoor"
                else -> "all"
            }
        val curated = curatedHotSpotsForCity(city, cat).map {
            it.poi.asTripStop(city).copy(isMeal = it.isFood, isIndoor = it.isIndoor, tip = it.highlight.take(36))
        }
        val live =
            SupabaseStore.fetchCityHotSpots(city, cat, limit = 10)
                .getOrNull()
                .orEmpty()
                .map { it.asTripStop(city) }
        remoteSuggestions = (curated + live).distinctBy { it.name }
    }

    val combinedSuggestions =
        remember(local, remoteSuggestions, theme) {
            val merged =
                if (theme == "不限") (local + remoteSuggestions).distinctBy { it.name }
                else (remoteSuggestions + local).distinctBy { it.name }
            draft.ranked(merged)
        }

    fun applyNlResult(resp: AiNlDraftResp) {
        val nextSettings =
            draft.settings.copy(
                pace = resp.pace.coerceIn(0, 2),
                mode = resp.mode.ifBlank { draft.settings.mode },
                theme = resp.theme.ifBlank { "不限" },
                companionType = resp.companionType.ifBlank { draft.settings.companionType },
                dailyBudgetCny = if (resp.dailyBudgetCny > 0) resp.dailyBudgetCny else draft.settings.dailyBudgetCny,
                lateStart = resp.lateStart,
                avoidQueues = resp.avoidQueues,
                arrivalSlot = resp.arrivalSlot.ifBlank { "morning" },
                departureSlot = resp.departureSlot.ifBlank { "evening" },
                firstDayStartExact = resp.arrivalTime.ifBlank { draft.settings.firstDayStartExact },
                lastDayEndExact = resp.departureTime.ifBlank { draft.settings.lastDayEndExact },
                hotelAnchor = resp.hotelAnchor ?: draft.settings.hotelAnchor,
                allowMultiCity = resp.allowMultiCity,
            )
        val mergedStops =
            if (resp.stops.isNotEmpty()) resp.stops.distinctBy { it.name.trim() }
            else draft.stops
        draft =
            draft.copy(
                city = resp.city.cityName().ifBlank { draft.city },
                days = resp.days.coerceIn(1, 10),
                settings = nextSettings,
                stops = mergedStops,
                customTitle = resp.suggestedTitle.ifBlank { draft.customTitle },
            )
        cityConfirmed = true
    }

    fun reauditPreviewInPlace(nextPlan: Plan, basePreview: TripPreview) {
        preview = basePreview.copy(plan = nextPlan, unplanned = nextPlan.unplannedStops())
        auditingPreview = true
        scope.launch {
            SupabaseStore.auditPlan(
                daysPlan = nextPlan.toPlannerDays(),
                flags = nextPlan.settings?.flags ?: draft.settings.flags,
                travelMode = nextPlan.settings?.mode ?: draft.settings.mode,
            ).onSuccess { resp ->
                val cur = preview
                if (cur != null && cur.plan.id == nextPlan.id) {
                    preview =
                        cur.copy(
                            audit =
                                PlannerAudit(
                                    score = resp.score,
                                    grade = resp.grade,
                                    hardCount = resp.hardCount,
                                    warnCount = resp.warnCount,
                                    summary = resp.summary,
                                    issues = resp.issues,
                                )
                        )
                }
            }
            auditingPreview = false
        }
    }

    fun update(next: TripDraft) {
        draft = next
        message = ""
    }

    val result = preview
    fun goBack() {
        if (busy) return
        message = ""
        when {
            preview != null -> preview = null
            else -> s.back()
        }
    }

    fun generatePlanNow() {
        if (busy) return
        if (
            tripDate(draft.settings.departure, "yyyyMMdd") <
                tripDate(System.currentTimeMillis(), "yyyyMMdd")
        ) {
            message = "出发日期已过，请返回第 2 步调整"
            return
        }
        if (draft.active.size > draft.days * 6) {
            message = "候选地点偏多，建议增加天数或减少到 ${draft.days * 6} 个以内"
            return
        }
        busy = true
        liveSolverSteps = listOf("连接云端多约束排程引擎…")
        message = ""
        scope.launch {
            try {
                val generated =
                    draft.arrange(combinedSuggestions) { _, txt ->
                        liveSolverSteps = (liveSolverSteps + txt).distinct()
                    }
                ensureActive()
                preview = generated
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message =
                    if (e is IllegalArgumentException) e.message ?: "请检查行程设置"
                    else "暂时无法生成路线，请检查网络或重新登录后重试"
            } finally {
                liveSolverSteps = emptyList()
                busy = false
            }
        }
    }

    fun saveConfirmedPreview(p: TripPreview) {
        if (busy) return
        if (p.plan.title.isBlank()) {
            message = "请填写行程名称"
            return
        }
        busy = true
        liveSolverSteps = listOf("保存行程与待计划池到云端…")
        message = ""
        scope.launch {
            try {
                if (s.confirmTrip(p)) {
                    if (s.stack.dropLast(1).lastOrNull() == "对话")
                        s.sendCloudMessage("一起看看这份行程：${p.plan.title}", planRef = p.plan.id)
                    s.back()
                    s.open("行程详情")
                } else {
                    message = "保存失败，预览已保留，请稍后重试"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = "保存失败，请检查网络后重试"
            } finally {
                liveSolverSteps = emptyList()
                busy = false
            }
        }
    }

    fun createEmptyShell() {
        if (busy) return
        busy = true
        liveSolverSteps = listOf("创建空白日程框架", "同步到云端计划列表")
        scope.launch {
            val emptyPlan = draft.createEmptyPlan()
            val emptyPreview = TripPreview(emptyPlan, null, emptyList(), emptyList(), emptyPlan.unplannedStops())
            if (s.confirmTrip(emptyPreview)) {
                s.back()
                s.open("行程详情")
                s.hint("已创建空白行程，可随时加点或从待计划池排入")
            } else {
                message = "创建空白行程失败，请检查网络"
            }
            liveSolverSteps = emptyList()
            busy = false
        }
    }

    BackHandler { goBack() }

    Column(Modifier.fillMaxSize().background(Milk)) {
        // Ultra-clean Minimal Top Bar (Back + optional trailing action)
        Row(
            Modifier.fillMaxWidth().background(Milk).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Tool(Icons.Rounded.ChevronLeft, "返回", Color.White) { goBack() }
            if (result != null) {
                Label("行程预览", 18, Ink, true, Modifier.weight(1f).padding(start = 6.dp))
                TextButton(onClick = { if (!busy) preview = null }) { Text("修改条件", color = Pine) }
            } else {
                Spacer(Modifier.weight(1f))
                if (cityConfirmed) {
                    TextButton(onClick = ::createEmptyShell, enabled = !busy) {
                        Text("建空白行程", color = Gray)
                    }
                }
            }
        }

        // Main Screen Content — 3 Distinct Screens + Preview
        Box(Modifier.weight(1f).clipToBounds()) {
            if (result != null) {
                PreviewPage(
                    s = s,
                    preview = result,
                    auditing = auditingPreview,
                    adjust = {
                        val suggested =
                            result.plan
                                .resolvedStops()
                                .filter { it.name in result.added }
                                .map {
                                    it.copy(
                                        startTime = "",
                                        endTime = "",
                                        dayIndex = 0,
                                        durationMin = 75,
                                    )
                                }
                        update(draft.changeStops(draft.active + suggested).copy(supplement = false))
                        preview = null
                    },
                    onReorderInDay = { dayZero, fromIdx, toIdx ->
                        val curDayStops = result.plan.stopsForDay(dayZero).toMutableList()
                        if (fromIdx in curDayStops.indices && toIdx in curDayStops.indices) {
                            val item = curDayStops.removeAt(fromIdx)
                            curDayStops.add(toIdx, item.copy(startTime = "", endTime = ""))
                            val normalized =
                                (0 until result.plan.days).flatMap { d ->
                                    val list = if (d == dayZero) curDayStops else result.plan.stopsForDay(d)
                                    list.map { it.copy(dayIndex = d + 1) }
                                }
                            val nextPlan =
                                result.plan.copy(
                                    stopDetails = normalized + result.plan.unplannedStops(),
                                    stopPlaces = normalized.map { it.name },
                                )
                            reauditPreviewInPlace(nextPlan, result)
                            s.hint("已调整「${item.name}」顺序并刷新路网")
                        }
                    },
                    onUpdateLegMode = { destStopName, newMode ->
                        val nextDetails =
                            result.plan.allStopsIncludingPool().map { st ->
                                if (st.name == destStopName) st.copy(legMode = newMode) else st
                            }
                        val nextPlan = result.plan.copy(stopDetails = nextDetails)
                        preview = result.copy(plan = nextPlan)
                        s.hint("前往「$destStopName」已切换为${transportLabelFor(newMode)}")
                    },
                    onSmartOptimizeTransport = {
                        val updatedScheduled =
                            (0 until result.plan.days).flatMap { dIdx ->
                                val dayList = result.plan.stopsForDay(dIdx)
                                dayList.mapIndexed { idx, st ->
                                    if (idx == 0) st.copy(dayIndex = dIdx + 1)
                                    else {
                                        val prev = dayList[idx - 1]
                                        val dist = haversineMeters(prev.lat, prev.lng, st.lat, st.lng)
                                        st.copy(
                                            dayIndex = dIdx + 1,
                                            legMode = smartRecommendedModeForDistance(dist),
                                        )
                                    }
                                }
                            }
                        val nextPlan =
                            result.plan.copy(
                                stopDetails = updatedScheduled + result.plan.unplannedStops(),
                                stopPlaces = updatedScheduled.map { it.name },
                            )
                        preview = result.copy(plan = nextPlan)
                        s.hint("已按各段实际距离自动匹配最优交通方式")
                    },
                    onMoveToDay = { stop, targetDayZero ->
                        val nextDetails =
                            result.plan.allStopsIncludingPool().map { st ->
                                if (st.name == stop.name) st.copy(dayIndex = targetDayZero + 1, startTime = "", endTime = "")
                                else st
                            }
                        val nextPlan =
                            result.plan.copy(
                                stopDetails = nextDetails,
                                stopPlaces = nextDetails.filter { it.dayIndex >= 0 }.map { it.name },
                            )
                        reauditPreviewInPlace(nextPlan, result)
                        s.hint("已将「${stop.name}」移到第 ${targetDayZero + 1} 天")
                    },
                    onMoveToPool = { stop ->
                        val nextDetails =
                            result.plan.allStopsIncludingPool().map { st ->
                                if (st.name == stop.name) st.copy(dayIndex = -1, startTime = "", endTime = "")
                                else st
                            }
                        val nextPlan =
                            result.plan.copy(
                                stopDetails = nextDetails,
                                stopPlaces = nextDetails.filter { it.dayIndex >= 0 }.map { it.name },
                            )
                        reauditPreviewInPlace(nextPlan, result)
                        s.hint("「${stop.name}」已暂存到待计划池")
                    },
                    onRemoveStop = { stop ->
                        val nextDetails = result.plan.allStopsIncludingPool().filterNot { it.name == stop.name }
                        val nextPlan =
                            result.plan.copy(
                                stopDetails = nextDetails,
                                stopPlaces = nextDetails.filter { it.dayIndex >= 0 }.map { it.name },
                            )
                        reauditPreviewInPlace(nextPlan, result)
                        s.hint("已移除「${stop.name}」并实时复检")
                    },
                    onPromoteFromPool = { stop, targetDayZero ->
                        val nextDetails =
                            result.plan.allStopsIncludingPool().map { st ->
                                if (st.name == stop.name) st.copy(dayIndex = targetDayZero + 1, startTime = "", endTime = "")
                                else st
                            }
                        val nextPlan =
                            result.plan.copy(
                                stopDetails = nextDetails,
                                stopPlaces = nextDetails.filter { it.dayIndex >= 0 }.map { it.name },
                            )
                        reauditPreviewInPlace(nextPlan, result)
                        s.hint("已将「${stop.name}」排入第 ${targetDayZero + 1} 天")
                    },
                    onAutoRepair = {
                        draft = draft.copy(supplement = true)
                        generatePlanNow()
                    },
                    rename = {
                        if (!busy) {
                            message = ""
                            preview = result.copy(plan = result.plan.copy(title = it.take(48)))
                        }
                    },
                )
            } else {
                ProgressiveCreatePlanScreen(
                    draft = draft,
                    cityConfirmed = cityConfirmed,
                    savedCountInCity = savedInCity.size,
                    onSelectCity = { chosen ->
                        val nextStops =
                            if (draft.settings.allowMultiCity) draft.stops
                            else draft.stops.filter { it.city.cityName() == chosen }
                        update(draft.copy(city = chosen, stops = nextStops))
                        cityConfirmed = true
                    },
                    onClearCity = { cityConfirmed = false },
                    onOpenDateSheet = { showDateSheet = true },
                    onOpenHotSpots = { showHotSpotsSheet = true },
                    onOpenSearchPlace = { showSearchPlaceSheet = true },
                    onOpenSaved = { sheet = "收藏" },
                    onOpenImportGuide = { sheet = "攻略" },
                    onOpenPreferenceSheet = { showPrefSheet = true },
                    onOpenCustomSpot = { showCustomSpot = true },
                    onOpenAiWorkshop = { showWorkshop = true },
                    onRemoveStop = { stop -> update(draft.changeStops(draft.active.filterNot { it.name == stop.name })) },
                    onClearStops = { update(draft.changeStops(emptyList())) },
                )
            }
        }

        // Clean Sticky Bottom Dock (exact Screenshot 3: AI 帮我规划 + 确认创建!)
        if (result != null || cityConfirmed) {
            HorizontalDivider(color = Hairline)
            Column(
                Modifier.fillMaxWidth()
                    .background(Color.White)
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (message.isNotEmpty()) Label(message, 13, Red)
                if (result != null) {
                    val hasHard = (result.audit?.hardCount ?: 0) > 0
                    val cta =
                        when {
                            busy -> "正在保存…"
                            hasHard -> "确认保存并稍后调整"
                            result.unplanned.isNotEmpty() -> "保存行程（含 ${result.unplanned.size} 站待计划）"
                            else -> "确认保存到我的计划"
                        }
                    Action(cta, Modifier.fillMaxWidth(), if (busy) Fog else Pine) {
                        saveConfirmedPreview(result)
                    }
                } else {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            Modifier.weight(1f)
                                .heightIn(min = 48.dp)
                                .shadow(4.dp, CircleShape, ambientColor = Color.Black.copy(.08f))
                                .clip(CircleShape)
                                .background(Color.White)
                                .border(1.dp, Hairline, CircleShape)
                                .clickable(enabled = !busy) { showWorkshop = true }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(16.dp), Pine)
                            Spacer(Modifier.width(6.dp))
                            Label("AI 帮我规划", 14, Ink, true)
                        }
                        Action(
                            if (busy) "排程中…" else "确认创建",
                            Modifier.weight(1f).heightIn(min = 48.dp),
                            if (busy) Fog else Pine,
                        ) {
                            generatePlanNow()
                        }
                    }
                }
            }
        }
    }

    if (busy) ProgressOverlay(liveSolverSteps, isSaving = result != null)
    if (sheet.isNotEmpty()) TripPicker(s, sheet, draft, entries, saved, { sheet = "" }, ::update)
    if (showHotSpotsSheet) {
        HotSpotsPickerSheet(
            city = draft.city,
            alreadySelectedNames = draft.active.map { it.name }.toSet(),
            onDismiss = { showHotSpotsSheet = false },
            onConfirmAdd = { addedStops ->
                update(draft.changeStops(draft.active + addedStops))
                s.hint("已添加 ${addedStops.size} 个${draft.city}热门地点")
            },
        )
    }
    if (showSearchPlaceSheet) {
        PoiSearchDialog(
            cityHint = draft.city,
            userLat = s.userLat,
            userLng = s.userLng,
            title = "搜索${draft.city}地点",
            showKindShortcuts = true,
            autoFocus = true,
            onOpenHotSpots = { showHotSpotsSheet = true },
            onOpenCustom = { showCustomSpot = true },
            onDismiss = { showSearchPlaceSheet = false },
            onSelectWithKind = { poi, kind ->
                val baseStop = poi.asTripStop(draft.city)
                val stop =
                    baseStop.copy(
                        stopKind = kind,
                        isIndoor = baseStop.isIndoor || kind == "hotel" || kind == "transit",
                    )
                if (kind == "hotel") {
                    update(draft.copy(settings = draft.settings.copy(hotelAnchor = stop)))
                    s.hint("已设入住酒店：${stop.name}")
                } else {
                    update(draft.changeStops(draft.active + stop))
                    s.hint(if (kind == "transit") "已添加交通枢纽：${stop.name}" else "已添加：${stop.name}")
                }
            },
        )
    }
    if (showDateSheet) {
        DateRangeCalendarSheet(
            initialStartMs = draft.settings.departure,
            initialDays = draft.days,
            onDismiss = { showDateSheet = false },
            onOpenAdvancedSchedule = { showAdvancedScheduleSheet = true },
            onConfirm = { startMs, pickedDays ->
                update(
                    draft.copy(
                        days = pickedDays,
                        settings = draft.settings.copy(departure = startMs),
                    )
                )
            },
        )
    }
    if (showAdvancedScheduleSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAdvancedScheduleSheet = false },
            containerColor = Milk,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Box(Modifier.fillMaxHeight(0.84f)) {
                StepScheduleScreen(
                    draft = draft,
                    bookingBusy = bookingBusy,
                    bookingStatus = bookingStatus,
                    onScanBooking = { pickBookingScreenshot() },
                    onPickHotel = { dayIdx -> showHotelSearchForDay = dayIdx ?: 0 },
                    onChange = ::update,
                )
            }
        }
    }
    if (showPrefSheet) {
        ModalBottomSheet(
            onDismissRequest = { showPrefSheet = false },
            containerColor = Milk,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Box(Modifier.fillMaxHeight(0.84f)) {
                StepPreferenceScreen(
                    settings = draft.settings,
                    onReset = {
                        update(
                            draft.copy(
                                settings =
                                    initial.settings.copy(departure = draft.settings.departure)
                            )
                        )
                    },
                    onChange = { update(draft.copy(settings = it)) },
                )
            }
        }
    }
    if (showWorkshop) {
        AiPlanWorkshopSheet(
            initialPrompt = "",
            currentCity = draft.city,
            onDismiss = { showWorkshop = false },
            onApplyDraft = { resp ->
                applyNlResult(resp)
                s.hint("AI 已为你填好全部三步，可继续调整或直接生成")
            },
        )
    }
    showHotelSearchForDay?.let { targetNight ->
        PoiSearchDialog(
            cityHint = draft.city,
            userLat = s.userLat,
            userLng = s.userLng,
            title = if (targetNight == 0) "选择主入住酒店 / 车站" else "选择第 $targetNight 天酒店",
            onDismiss = { showHotelSearchForDay = null },
            onSelect = { poi ->
                val anchor =
                    poi.asTripStop(draft.city).copy(isIndoor = true, isMeal = false, tip = "住宿/出发锚点")
                if (targetNight == 0) {
                    update(draft.copy(settings = draft.settings.copy(hotelAnchor = anchor)))
                    s.hint("已设出发锚点：${anchor.name}")
                } else {
                    update(
                        draft.copy(
                            settings =
                                draft.settings.copy(
                                    dayHotels = draft.settings.dayHotels + (targetNight to anchor)
                                )
                        )
                    )
                    s.hint("已设第 $targetNight 天酒店：${anchor.name}")
                }
                showHotelSearchForDay = null
            },
        )
    }
    if (showCustomSpot) {
        CustomSpotDialog(
            city = draft.city,
            fallbackLat = combinedSuggestions.firstOrNull()?.lat ?: s.userLat ?: 34.219,
            fallbackLng = combinedSuggestions.firstOrNull()?.lng ?: s.userLng ?: 108.964,
            onDismiss = { showCustomSpot = false },
            onAdd = { stop ->
                update(draft.changeStops(draft.active + stop))
                showCustomSpot = false
                s.hint("已添加：${stop.name}")
            },
        )
    }
}
