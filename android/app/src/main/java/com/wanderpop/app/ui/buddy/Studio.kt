package com.wanderpop.app.ui.buddy

import android.app.Application
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wanderpop.app.BuildConfig
import com.wanderpop.app.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class Entry(
    val title: String,
    val place: String,
    @kotlinx.serialization.Transient val image: Int = R.drawable.art_coast,
    val author: String,
    val tag: String,
    val lat: Double,
    val lng: Double,
    val city: String = "西安",
    val body: String = "",
    val photos: List<String> = emptyList(),
    val public: Boolean = true,
    val id: String = place,
    val likes: Int = -1,
    val bookmarkCount: Int = 0,
    val commentCount: Int = 0,
    val coverKey: String = "",
    val authorId: String = "",
    val address: String = "",
    val district: String = "",
)

val places =
    listOf(
        Entry("等一场大雁塔的蓝调时刻", "大雁塔北广场", R.drawable.art_xian, "长安阿梨", "夜游", 34.224, 108.965),
        Entry("藏在树影里的小院，适合发呆一下午", "曲江隐世咖啡", R.drawable.art_cafe, "松果酱", "室内避雨", 34.214, 108.977),
        Entry("这条街的灯，要等到傍晚才好看", "大唐不夜城", R.drawable.spot_datang, "橘子海", "避坑日记", 34.211, 108.963),
        Entry("天台上，和大雁塔合张影", "大悦城天台", R.drawable.spot_rooftop, "糯米团子", "小众冷门", 34.219, 108.958),
        Entry("赶在开门时吃到第一炉脆馍", "翠华路", R.drawable.spot_roujiamo, "辣椒小橘", "小众冷门", 34.225, 108.95),
        Entry("下雨天也能走进长安", "长安十二时辰", R.drawable.spot_changan12, "阿宇", "室内避雨", 34.216, 108.969),
        Entry("绕开人潮，在湖边看灯影", "紫云楼", R.drawable.spot_furong, "晚风", "避坑日记", 34.212, 108.984),
        Entry("沿着洱海慢慢骑", "洱海生态廊道", R.drawable.art_dali, "桃子汽水", "小众冷门", 25.72, 100.2, "大理"),
        Entry("走进海风里", "环岛路", R.drawable.art_coast, "阿南", "小众冷门", 24.44, 118.14, "厦门"),
        Entry("一杯茶坐到落日", "人民公园鹤鸣茶社", R.drawable.cover_chengdu, "圆仔", "室内避雨", 30.66, 104.06, "成都"),
        Entry("看浪之前先看潮汐", "日月湾", R.drawable.cover_wanning, "浪花阿哲", "避坑日记", 18.62, 110.19, "万宁"),
        Entry("山野漫游手记", "禾木村", R.drawable.cover_altay, "长安阿梨", "小众冷门", 48.57, 87.44, "阿勒泰"),
    )
val names = listOf("阿橘", "小北", "芋圆", "葵葵", "长安阿梨", "桃子汽水")
val topics = listOf("旧书店里藏着一家咖啡馆", "骑车去看海边日落", "博物馆的雨天路线", "清晨的花市和早餐", "天台拍照的最佳时刻", "洱海边的骑行路线")
val risks = listOf("绝不早起", "排队超过 20 分钟", "人挤人", "预算超标", "一天走两万步")

@Serializable
data class Plan(
    val title: String,
    val stops: List<Int>,
    val dates: String,
    val status: String = "待出发",
    val days: Int = 1,
    val id: String = "",
    val stopPlaces: List<String> = emptyList(),
    val stopDetails: List<PlanStop> = emptyList(),
    val coverKey: String = "",
) {
    fun resolvedStops(): List<PlanStop> {
        if (stopDetails.isNotEmpty()) return stopDetails
        val fromNames =
            stopPlaces.mapNotNull { name ->
                places.firstOrNull { it.place == name || name.contains(it.place) }?.let { e ->
                    PlanStop(e.place, e.city, e.address, e.lat, e.lng, keyForDrawable(e.image))
                }
            }
        if (fromNames.isNotEmpty()) return fromNames
        return stops.mapNotNull { idx ->
            places.getOrNull(idx)?.let { e ->
                PlanStop(e.place, e.city, e.address, e.lat, e.lng, keyForDrawable(e.image))
            }
        }
    }

    fun stopsForDay(dayZeroIdx: Int): List<PlanStop> {
        val all = resolvedStops()
        val hasExplicitDays = all.any { it.dayIndex > 0 }
        if (hasExplicitDays) {
            return all.filter { it.dayIndex == dayZeroIdx + 1 }
        }
        val safeDays = days.coerceAtLeast(1)
        val size = ((all.size + safeDays - 1) / safeDays).coerceAtLeast(1)
        return all.drop(dayZeroIdx * size).take(size)
    }

    fun toPlannerDays(): List<PlannerDayDto> {
        val safeDays = days.coerceAtLeast(1)
        return (0 until safeDays).map { dIdx ->
            val stList =
                stopsForDay(dIdx).mapIndexed { i, st ->
                    PlannerStopDto(
                        name = st.name,
                        city = st.city,
                        address = st.address,
                        lat = st.lat,
                        lng = st.lng,
                        coverKey = st.coverKey,
                        startTime = st.startTime.ifBlank { "%02d:00".format(java.util.Locale.US, 10 + i * 2) },
                        endTime = st.endTime.ifBlank { "%02d:30".format(java.util.Locale.US, 11 + i * 2) },
                        durationMin = st.durationMin,
                        isIndoor = st.isIndoor,
                        isMeal = st.isMeal,
                        tip = st.tip,
                    )
                }
            PlannerDayDto(day = dIdx + 1, stops = stList)
        }
    }
}

fun flattenPlannerDays(daysPlan: List<PlannerDayDto>): List<PlanStop> =
    daysPlan.flatMap { dp ->
        dp.stops.map { st ->
            PlanStop(
                name = st.name,
                city = st.city,
                address = st.address,
                lat = st.lat,
                lng = st.lng,
                coverKey = st.coverKey,
                dayIndex = dp.day,
                startTime = st.startTime,
                endTime = st.endTime,
                durationMin = st.durationMin,
                isIndoor = st.isIndoor,
                isMeal = st.isMeal,
                tip = st.tip,
            )
        }
    }

@Serializable
data class Memo(
    val time: String,
    val text: String,
    val audio: String = "",
    val synced: Boolean = true,
    val typed: Boolean = false,
    val id: String = "",
)

@Serializable
data class Message(
    val text: String,
    val mine: Boolean = false,
    val place: Int? = null,
    val plan: Int? = null,
    val audio: String = "",
    val time: String = now("HH:mm"),
)

fun now(pattern: String) =
    java.text.SimpleDateFormat(pattern, java.util.Locale.CHINA).format(java.util.Date())

@Serializable
data class Journal(
    val ready: Boolean = false,
    val pet: String = "青团",
    val user: String = "小熊漫游家",
    val bio: String = "爱慢慢走，也爱收集小城的黄昏。",
    val avatarUrl: String = "",
    val prefs: Map<String, Float> = emptyMap(),
    val flags: Map<String, Boolean> = emptyMap(),
    val saved: Set<String> = setOf("post_xian_cafe", "post_dali_erhai", "post_xian_rooftop"),
    val likes: Set<String> = emptySet(),
    val notes: List<Entry> =
        listOf(places[8].copy(public = false, id = "mine1"), places[10].copy(id = "mine2")),
    val plans: List<Plan> =
        listOf(
            Plan("西安 · 追着晚霞逛长安", listOf(3, 0, 2, 4, 1, 6), "12.28 — 12.29", days = 2, id = "plan_xian_2d"),
            Plan("大理 · 洱海慢骑", listOf(7), "11.08", "已完成", id = "plan_dali_1d"),
            Plan("厦门 · 海边散步", listOf(8), "10.03", "已完成", id = "plan_xiamen_1d"),
        ),
    val memos: List<Memo> =
        listOf(
            Memo("昨天  18:25", "下次想去海边看日落，带上相机。", id = "memo_1"),
            Memo("周六  14:10", "下雨天，躲进咖啡馆听雨也很舒服。", id = "memo_2"),
        ),
    val memories: List<String> = listOf("喜欢街角的小咖啡馆", "周末更爱慢慢逛", "喜欢拍蓝调时刻"),
    val images: List<String> = emptyList(),
    val screenshots: List<String> = emptyList(),
    val chats: Map<Int, List<Message>> = emptyMap(),
    val seen: Set<Int> = emptySet(),
    val visited: List<Int> = listOf(0, 1, 2),
    val skipped: Set<Int> = emptySet(),
    val tried: Set<Int> = setOf(1),
    val requests: Set<Int> = emptySet(),
    val friends: Set<Int> = setOf(4, 5),
)

class Studio(app: Application) : AndroidViewModel(app) {
    private val codec = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }
    private val storage = app.getSharedPreferences("buddy_local", 0)
    var data by
        mutableStateOf(
            runCatching { codec.decodeFromString<Journal>(storage.getString("journal", "")!!) }
                .getOrDefault(Journal())
                .let { journal ->
                    journal.copy(
                        notes =
                            journal.notes.map { note ->
                                note.copy(
                                    image =
                                        if (note.coverKey.isNotBlank()) drawableForKey(note.coverKey)
                                        else places.firstOrNull { it.place == note.place }?.image
                                            ?: R.drawable.art_coast
                                )
                            }
                    )
                }
        )
        private set

    // Auth state (M2.1 / M2.2)
    var signedIn by mutableStateOf(false)
        private set
    var authBusy by mutableStateOf(false)
        private set
    var authError by mutableStateOf("")
        private set
    var authUsername by mutableStateOf("")
        private set
    var authUserId by mutableStateOf("")
        private set

    // Live Supabase cloud & FastAPI gateway state (M1 / M2 / M3)
    var cloudConnected by mutableStateOf(false)
        private set
    var cloudSyncing by mutableStateOf(false)
        private set
    var cloudStatus by mutableStateOf(if (SupabaseStore.isConfigured) "等待登录…" else "本地模式")
        private set
    var backendStatus by mutableStateOf("未检测（${BuildConfig.BACKEND_BASE_URL}）")
        private set
    var cloudUsers by mutableStateOf<List<SupaUser>>(emptyList())
        private set
    var cloudMemories by mutableStateOf<List<SupaMemory>>(emptyList())
        private set
    var cloudPosts by mutableStateOf<List<Entry>>(emptyList())
        private set
    var cloudVisitCards by mutableStateOf<List<SupaVisitCard>>(emptyList())
        private set
    var cloudConversations by mutableStateOf<List<SupaConversation>>(emptyList())
        private set
    var cloudMessages by mutableStateOf<Map<String, List<SupaMessage>>>(emptyMap())
        private set
    var activeConvId by mutableStateOf("")

    // M4 Realtime, Social Follows, Group Members, Post Comments, Peer Profile
    var realtimeConnected by mutableStateOf(false)
        private set
    var allFollows by mutableStateOf<List<SupaFollow>>(emptyList())
        private set
    var groupMembersByConv by mutableStateOf<Map<String, List<SupaGroupMember>>>(emptyMap())
        private set
    var postComments by mutableStateOf<Map<String, List<SupaComment>>>(emptyMap())
        private set
    var commentsLoadingPostId by mutableStateOf("")
        private set
    var viewingPeerId by mutableStateOf("")

    private val realtimeClient =
        SupabaseRealtimeClient(
            scope = viewModelScope,
            onConnectionChanged = { connected ->
                viewModelScope.launch { realtimeConnected = connected }
            },
            onMessageInserted = { msg ->
                viewModelScope.launch { handleRealtimeMessage(msg) }
            },
            onConversationChanged = {
                viewModelScope.launch {
                    SupabaseStore.fetchConversations().onSuccess { convs ->
                        if (convs.isNotEmpty()) {
                            val inChat = stack.lastOrNull() == "对话"
                            cloudConversations =
                                convs.map {
                                    if (inChat && it.id == activeConvId) it.copy(unreadCount = 0)
                                    else it
                                }
                        }
                    }
                }
            },
            onCommentInserted = { cmt ->
                viewModelScope.launch { handleRealtimeComment(cmt) }
            },
        )

    private fun handleRealtimeMessage(msg: SupaMessage) {
        if (!msg.isMine && msg.conversationId == aiStreamingConvId) {
            aiStreamingConvId = ""
            aiStreamingText = ""
        }
        val current = cloudMessages[msg.conversationId].orEmpty()
        if (current.none { it.id == msg.id }) {
            cloudMessages = cloudMessages + (msg.conversationId to (current + msg))
        }
        val viewingThisRoom = stack.lastOrNull() == "对话" && activeConvId == msg.conversationId
        cloudConversations =
            cloudConversations
                .map { c ->
                    if (c.id == msg.conversationId) {
                        val preview =
                            if (c.kind == "group" && !msg.isMine) "${msg.senderName}：${msg.content}"
                            else msg.content
                        val nextUnread =
                            if (viewingThisRoom || msg.isMine) 0 else (c.unreadCount + 1)
                        c.copy(
                            lastMessagePreview = preview,
                            lastMessageAt = msg.createdAt,
                            unreadCount = nextUnread,
                        )
                    } else c
                }
                .sortedByDescending { it.kind == "companion" || it.id == msg.conversationId }
        if (viewingThisRoom && !msg.isMine) {
            viewModelScope.launch { SupabaseStore.clearUnread(msg.conversationId) }
        }
    }

    private fun handleRealtimeComment(cmt: SupaComment) {
        val cur = postComments[cmt.postId].orEmpty()
        if (cur.none { it.id == cmt.id }) {
            postComments = postComments + (cmt.postId to (cur + cmt))
            cloudPosts =
                cloudPosts.map {
                    if (it.id == cmt.postId) it.copy(commentCount = it.commentCount + 1) else it
                }
        }
    }

    override fun onCleared() {
        realtimeClient.stop()
        super.onCleared()
    }

    // M5 LBS state: live user location, reverse-geocoded city/landmark, and cached Tencent routes
    var userLat by mutableStateOf<Double?>(null)
        private set
    var userLng by mutableStateOf<Double?>(null)
        private set
    var detectedCity by mutableStateOf("")
        private set
    var detectedLandmark by mutableStateOf("")
        private set
    var routeCache by mutableStateOf<Map<String, LbsBatchRoute>>(emptyMap())
        private set
    var routeLoadingKey by mutableStateOf("")
        private set
    var draftEntry by mutableStateOf<Entry?>(null)

    // M7 Multi-Constraint Planner, Audit & Millisecond Local Repair state
    var planAudits by mutableStateOf<Map<String, PlannerAudit>>(emptyMap())
        private set
    var plannerBusy by mutableStateOf(false)
        private set
    var lastRepairBanner by mutableStateOf("")
        private set

    // M6 DeepSeek AI live streaming state
    var aiStreamingConvId by mutableStateOf("")
        private set
    var aiStreamingText by mutableStateOf("")
        private set

    fun parseGuideAndBuildPlan(
        rawText: String,
        cityHint: String,
        onReady: (Plan) -> Unit,
    ) {
        viewModelScope.launch {
            plannerBusy = true
            hint("DeepSeek 正在解析攻略并匹配腾讯真实坐标…")
            SupabaseStore.parseTravelGuide(rawText, cityHint)
                .onSuccess { parsed ->
                    val parsedStops =
                        if (parsed.daysPlan.isNotEmpty()) flattenPlannerDays(parsed.daysPlan)
                        else parsed.stops
                    if (parsedStops.isEmpty()) {
                        hint("未能从文本中识别出具体地点，请补充景点名称")
                        plannerBusy = false
                        return@onSuccess
                    }
                    val days = parsed.suggestedDays.coerceIn(1, 5)
                    val cal = java.util.Calendar.getInstance()
                    val fmt = java.text.SimpleDateFormat("MM.dd", java.util.Locale.CHINA)
                    cal.add(java.util.Calendar.DATE, 1)
                    val start = fmt.format(cal.time)
                    cal.add(java.util.Calendar.DATE, days - 1)
                    val planId = "plan_${System.currentTimeMillis()}"
                    val created =
                        Plan(
                            title = parsed.suggestedTitle.ifBlank { "${parsed.detectedCity} · AI 解析攻略" },
                            stops = emptyList(),
                            dates = "$start — ${fmt.format(cal.time)}",
                            days = days,
                            id = planId,
                            stopPlaces = parsedStops.map { it.name },
                            stopDetails = parsedStops,
                            coverKey = parsedStops.firstOrNull()?.coverKey ?: "art_xian",
                        )
                    plan = data.plans.size
                    savePlanToCloud(created)
                    val warnNote = parsed.aiWarnings.firstOrNull()?.let { " · 预警：$it" }.orEmpty()
                    lastRepairBanner = "DeepSeek 已解析 ${parsedStops.size} 站（${parsed.elapsedMs} ms）$warnNote"
                    auditCurrentPlan(created, silent = false)
                    onReady(created)
                }
                .onFailure { err ->
                    hint(err.message ?: "DeepSeek 攻略解析失败")
                }
            plannerBusy = false
        }
    }

    fun distillMemoriesNow() {
        viewModelScope.launch {
            SupabaseStore.extractMemoriesFromMemos()
                .onSuccess { resp ->
                    if (resp.addedMemories.isNotEmpty()) {
                        cloudMemories = resp.addedMemories + cloudMemories
                        val merged = (resp.addedMemories.map { it.content } + data.memories).distinct()
                        save(data.copy(memories = merged))
                        hint("DeepSeek 新提炼 ${resp.addedMemories.size} 条旅行偏好记忆")
                    }
                }
        }
    }

    fun auditCurrentPlan(plan: Plan, silent: Boolean = true, onDone: ((PlannerAudit) -> Unit)? = null) {
        if (plan.id.isBlank() || plan.resolvedStops().isEmpty()) return
        viewModelScope.launch {
            if (!silent) plannerBusy = true
            SupabaseStore.auditPlan(
                daysPlan = plan.toPlannerDays(),
                flags = data.flags,
                travelMode = preferredTravelMode(),
            ).onSuccess { resp ->
                val audit =
                    PlannerAudit(
                        score = resp.score,
                        grade = resp.grade,
                        hardCount = resp.hardCount,
                        warnCount = resp.warnCount,
                        summary = resp.summary,
                        issues = resp.issues,
                    )
                planAudits = planAudits + (plan.id to audit)
                onDone?.invoke(audit)
                if (!silent) hint("体检完成：${audit.score} 分（${audit.grade}）")
            }.onFailure { err ->
                if (!silent) hint(err.message ?: "行程体检失败")
            }
            if (!silent) plannerBusy = false
        }
    }

    fun generateSmartPlan(
        title: String,
        city: String,
        days: Int,
        dates: String,
        candidateStops: List<PlanStop>,
        autoFill: Boolean = true,
        onReady: (Plan, PlannerGenerateResp?) -> Unit,
    ) {
        viewModelScope.launch {
            plannerBusy = true
            val planId = "plan_${System.currentTimeMillis()}"
            val resp =
                SupabaseStore.generateSmartPlan(
                    city = city,
                    days = days,
                    candidateStops = candidateStops,
                    flags = data.flags,
                    travelMode = preferredTravelMode(),
                    autoFill = autoFill,
                ).getOrNull()
            val finalStops =
                if (resp != null && resp.daysPlan.isNotEmpty()) flattenPlannerDays(resp.daysPlan)
                else candidateStops
            val finalDays = if (resp != null && resp.daysPlan.isNotEmpty()) resp.daysPlan.size else days
            val created =
                Plan(
                    title = title,
                    stops = emptyList(),
                    dates = dates,
                    days = finalDays,
                    id = planId,
                    stopPlaces = finalStops.map { it.name },
                    stopDetails = finalStops,
                    coverKey = finalStops.firstOrNull()?.coverKey ?: "art_xian",
                )
            if (resp?.audit != null) {
                planAudits = planAudits + (planId to resp.audit)
            }
            plan = data.plans.size
            savePlanToCloud(created)
            plannerBusy = false
            if (resp != null) {
                hint("智能排程完成（${resp.elapsedMs} ms · ${resp.score} 分）")
            }
            onReady(created, resp)
        }
    }

    fun smartReschedulePlan(plan: Plan, onDone: (Plan, PlannerAudit?) -> Unit = { _, _ -> }) {
        val stops = plan.resolvedStops()
        if (stops.isEmpty()) return
        viewModelScope.launch {
            plannerBusy = true
            val city = stops.first().city.ifBlank { "西安" }
            SupabaseStore.generateSmartPlan(
                city = city,
                days = plan.days.coerceAtLeast(1),
                candidateStops = stops,
                flags = data.flags,
                travelMode = preferredTravelMode(),
                autoFill = false,
            ).onSuccess { resp ->
                val rescheduled = flattenPlannerDays(resp.daysPlan)
                val updated =
                    plan.copy(
                        days = resp.daysPlan.size.coerceAtLeast(1),
                        stopPlaces = rescheduled.map { it.name },
                        stopDetails = rescheduled,
                    )
                savePlanToCloud(updated)
                if (resp.audit != null) {
                    planAudits = planAudits + (updated.id to resp.audit)
                }
                lastRepairBanner = "智能重排完成（${resp.elapsedMs} ms · 体检 ${resp.score} 分）"
                hint(lastRepairBanner)
                onDone(updated, resp.audit)
            }.onFailure { err ->
                hint(err.message ?: "智能重排失败")
            }
            plannerBusy = false
        }
    }

    fun previewRepairDay(
        plan: Plan,
        targetDay: Int,
        scenario: String,
        targetStopName: String? = null,
        newStop: PlanStop? = null,
        delayMinutes: Int = 90,
        onResult: (Result<PlannerRepairResp>) -> Unit,
    ) {
        viewModelScope.launch {
            plannerBusy = true
            val res =
                SupabaseStore.repairPlanDay(
                    daysPlan = plan.toPlannerDays(),
                    targetDay = targetDay,
                    scenario = scenario,
                    targetStopName = targetStopName,
                    newStop = newStop,
                    delayMinutes = delayMinutes,
                    flags = data.flags,
                    travelMode = preferredTravelMode(),
                )
            plannerBusy = false
            onResult(res)
        }
    }

    fun applyRepairResult(plan: Plan, resp: PlannerRepairResp) {
        val repairedStops = flattenPlannerDays(resp.daysPlan)
        val updated =
            plan.copy(
                days = resp.daysPlan.size.coerceAtLeast(1),
                stopPlaces = repairedStops.map { it.name },
                stopDetails = repairedStops,
            )
        savePlanToCloud(updated)
        if (resp.audit != null) {
            planAudits = planAudits + (updated.id to resp.audit)
        }
        val summary = resp.diff?.summary ?: "局部修复已应用"
        lastRepairBanner = "⚡ ${resp.elapsedMs} ms · $summary"
        hint("已应用局部修复（耗时 ${resp.elapsedMs} ms）")
    }

    fun updateUserLocation(lat: Double, lng: Double, onCityDetected: ((String) -> Unit)? = null) {
        userLat = lat
        userLng = lng
        viewModelScope.launch {
            SupabaseStore.reverseGeocode(lat, lng).onSuccess { geo ->
                if (geo.city.isNotBlank()) {
                    detectedCity = geo.city
                    onCityDetected?.invoke(geo.city)
                }
                if (geo.landmark.isNotBlank()) {
                    detectedLandmark = geo.landmark
                }
            }
        }
    }

    fun preferredTravelMode(): String =
        when (data.prefs["交通"]?.toInt() ?: 0) {
            1 -> "transit"
            2 -> "driving"
            else -> "walking"
        }

    fun loadDayRoute(stops: List<PlanStop>, mode: String) {
        if (stops.size < 2) return
        val key = routeKey(stops, mode)
        if (routeCache.containsKey(key) || routeLoadingKey == key) return
        viewModelScope.launch {
            routeLoadingKey = key
            SupabaseStore.computeBatchRoute(stops, mode)
                .onSuccess { res -> routeCache = routeCache + (key to res) }
            if (routeLoadingKey == key) routeLoadingKey = ""
        }
    }

    fun routeKey(stops: List<PlanStop>, mode: String): String =
        mode + "|" + stops.joinToString(";") { "%.4f,%.4f".format(java.util.Locale.US, it.lat, it.lng) }

    fun distanceLabel(lat: Double, lng: Double, city: String): String {
        val refLat = userLat ?: cityCenter(city).first
        val refLng = userLng ?: cityCenter(city).second
        return formatDistanceMeters(haversineMeters(refLat, refLng, lat, lng))
    }

    private fun cityCenter(city: String): Pair<Double, Double> =
        when (city) {
            "西安" -> 34.2190 to 108.9640
            "大理" -> 25.7145 to 100.1932
            "厦门" -> 24.4420 to 118.1100
            "成都" -> 30.6586 to 104.0648
            "万宁" -> 18.6221 to 110.2035
            "阿勒泰" -> 48.5750 to 87.4410
            else -> 34.2190 to 108.9640
        }

    init {
        SupabaseStore.init(app)
        if (SupabaseStore.isAuthenticated) {
            signedIn = true
            authUserId = SupabaseStore.session.userId
            authUsername = SupabaseStore.session.username
            refreshFromCloud(silent = true)
            realtimeClient.start()
        }
    }

    fun clearAuthError() {
        authError = ""
    }

    fun loginAccount(account: String, password: String) {
        if (account.isBlank() || password.length < 6) {
            authError = "请输入账号和至少 6 位密码"
            return
        }
        viewModelScope.launch {
            authBusy = true
            authError = ""
            SupabaseStore.login(account.trim(), password)
                .onSuccess { session ->
                    signedIn = true
                    authUserId = session.userId
                    authUsername = session.username
                    if (!data.ready) save(data.copy(ready = true))
                    refreshFromCloud(silent = true)
                    realtimeClient.start()
                    hint("登录成功，已连接云端账号 @${session.username}")
                }
                .onFailure { err ->
                    authError = err.message ?: "登录失败，请检查账号密码"
                }
            authBusy = false
        }
    }

    fun registerAccount(username: String, password: String, nickname: String, petName: String) {
        if (username.trim().length < 2 || password.length < 6) {
            authError = "用户名至少 2 位，密码至少 6 位"
            return
        }
        viewModelScope.launch {
            authBusy = true
            authError = ""
            SupabaseStore.register(
                username.trim(),
                password,
                nickname.trim().ifBlank { username.trim() },
                petName.trim().ifBlank { "青团" },
            )
                .onSuccess { session ->
                    signedIn = true
                    authUserId = session.userId
                    authUsername = session.username
                    save(
                        Journal(
                            ready = false,
                            user = nickname.trim().ifBlank { session.username },
                            pet = petName.trim().ifBlank { "青团" },
                        )
                    )
                    refreshFromCloud(silent = true)
                    realtimeClient.start()
                    hint("注册成功，欢迎加入 WanderPop！")
                }
                .onFailure { err ->
                    authError = err.message ?: "注册失败，请换个用户名重试"
                }
            authBusy = false
        }
    }

    fun loginDemoAccount() = loginAccount("bear", "password123")

    fun logoutAccount() {
        realtimeClient.stop()
        SupabaseStore.logout()
        signedIn = false
        authUserId = ""
        authUsername = ""
        cloudConnected = false
        realtimeConnected = false
        cloudStatus = "已退出登录"
        cloudPosts = emptyList()
        cloudVisitCards = emptyList()
        cloudConversations = emptyList()
        cloudMessages = emptyMap()
        cloudMemories = emptyList()
        allFollows = emptyList()
        groupMembersByConv = emptyMap()
        postComments = emptyMap()
        planAudits = emptyMap()
        routeCache = emptyMap()
        routeLoadingKey = ""
        aiStreamingConvId = ""
        aiStreamingText = ""
        lastRepairBanner = ""
        userLat = null
        userLng = null
        detectedCity = ""
        detectedLandmark = ""
        stack.clear()
        sheet = ""
        tab = 0
        hint("已退出当前账号")
    }

    fun checkBackendGateway() {
        viewModelScope.launch {
            backendStatus = "检测中…"
            SupabaseStore.checkBackendHealth()
                .onSuccess { backendStatus = "FastAPI 在线（${BuildConfig.BACKEND_BASE_URL}）" }
                .onFailure { backendStatus = "FastAPI 未连（${BuildConfig.BACKEND_BASE_URL}），当前直连 Supabase 云端" }
        }
    }

    fun save(next: Journal) {
        data = next
        storage.edit().putString("journal", codec.encodeToString(next)).apply()
    }

    // Default to Tencent online map whenever a map key is configured; user can switch in Settings.
    var useOnlineMap by
        mutableStateOf(storage.getBoolean("useOnlineMap", BuildConfig.HAS_MAP_KEY))
        private set

    fun selectMap(online: Boolean, persist: Boolean = true) {
        useOnlineMap = online
        if (persist) {
            storage.edit().putBoolean("useOnlineMap", online).apply()
        }
    }

    fun mapLoaded() {
        if (useOnlineMap) storage.edit().putBoolean("useOnlineMap", true).apply()
    }

    fun refreshFromCloud(silent: Boolean = false) {
        if (!SupabaseStore.isConfigured || !SupabaseStore.isAuthenticated || cloudSyncing) return
        viewModelScope.launch {
            cloudSyncing = true
            val res = SupabaseStore.fetchSnapshot()
            res.onSuccess { snap ->
                cloudConnected = true
                cloudStatus =
                    "已登录 @${authUsername.ifBlank { snap.me?.username ?: "user" }} · ${snap.users.size} 位旅友 · ${snap.posts.size} 篇日记 · ${snap.messages.size} 条消息"
                cloudUsers = snap.users
                cloudMemories = snap.memories

                val mappedPosts =
                    snap.posts.map { p ->
                        Entry(
                            title = p.title,
                            place = p.place,
                            image = drawableForKey(p.coverKey),
                            author = p.authorName,
                            tag = p.tag,
                            lat = p.lat,
                            lng = p.lng,
                            city = p.city,
                            body = p.body,
                            photos = p.photos,
                            public = p.isPublic,
                            id = p.id,
                            likes = p.likeCount,
                            bookmarkCount = p.bookmarkCount,
                            commentCount = p.commentCount,
                            coverKey = p.coverKey,
                            authorId = p.authorId,
                            address = p.address,
                            district = p.district,
                        )
                    }
                cloudPosts = mappedPosts.filter { it.public }
                cloudVisitCards = snap.visitCards
                cloudConversations = snap.conversations
                cloudMessages = snap.messages.groupBy { it.conversationId }
                allFollows = snap.follows
                groupMembersByConv = snap.groupMembers.groupBy { it.conversationId }
                if (activeConvId.isBlank() && snap.conversations.isNotEmpty()) {
                    activeConvId = snap.conversations.first().id
                }

                val uid = SupabaseStore.currentUserId
                val myCloudNotes = mappedPosts.filter { it.authorId == uid }
                val cloudLikes =
                    snap.interactions.filter { it.kind == "like" }.map { it.postId }.toSet()
                val cloudSaved =
                    snap.interactions.filter { it.kind == "save" }.map { it.postId }.toSet()
                val cloudPlans =
                    snap.plans.map { sp ->
                        val stopIndices =
                            sp.stopPlaces.mapNotNull { placeName ->
                                places.indexOfFirst { it.place == placeName || placeName.contains(it.place) }.takeIf { it >= 0 }
                            }
                        Plan(
                            title = sp.title,
                            stops = if (stopIndices.isNotEmpty()) stopIndices else listOf(0),
                            dates = sp.dates,
                            status = sp.status,
                            days = sp.days,
                            id = sp.id,
                            stopPlaces = sp.stopPlaces,
                            stopDetails = sp.stopsDetail,
                            coverKey = sp.coverKey,
                        )
                    }
                val cloudMemos =
                    snap.memos.map { sm ->
                        Memo(
                            time = sm.timeLabel,
                            text = sm.content,
                            audio = sm.audioUrl,
                            synced = sm.synced,
                            typed = sm.typed,
                            id = sm.id,
                        )
                    }

                val cur = data
                save(
                    cur.copy(
                        user = snap.me?.nickname?.takeIf { it.isNotBlank() } ?: cur.user,
                        bio = snap.me?.bio?.takeIf { it.isNotBlank() } ?: cur.bio,
                        pet = snap.me?.petName?.takeIf { it.isNotBlank() } ?: cur.pet,
                        avatarUrl = snap.me?.avatarUrl ?: cur.avatarUrl,
                        prefs = snap.preferences?.prefs?.takeIf { it.isNotEmpty() } ?: cur.prefs,
                        flags = snap.preferences?.flags?.takeIf { it.isNotEmpty() } ?: cur.flags,
                        memories = if (snap.memories.isNotEmpty()) snap.memories.map { it.content } else cur.memories,
                        notes = myCloudNotes,
                        likes = cloudLikes,
                        saved = cloudSaved,
                        plans = if (cloudPlans.isNotEmpty()) cloudPlans else cur.plans,
                        memos = cloudMemos,
                    )
                )
                if (!silent) hint("已从 Supabase 同步最新云端数据")
            }.onFailure { err ->
                cloudStatus = "同步异常（${err.message?.take(28) ?: "网络不可用"}）"
                if (!silent) hint("同步失败，当前使用本地缓存")
            }
            cloudSyncing = false
        }
    }

    fun exploreEntries(): List<Entry> {
        val base = if (cloudPosts.isNotEmpty()) cloudPosts else places
        val minePublic = data.notes.filter { it.public }
        return (minePublic + base).distinctBy { it.id }
    }

    fun allKnownEntries(): List<Entry> =
        (data.notes + cloudPosts + places).distinctBy { it.id }

    fun findEntry(ref: String): Entry? =
        allKnownEntries().firstOrNull { it.id == ref || it.place == ref }

    fun totalUnreadCount(): Int =
        if (cloudConversations.isNotEmpty()) cloudConversations.sumOf { it.unreadCount }
        else 0

    fun messagesFor(convId: String): List<SupaMessage> = cloudMessages[convId].orEmpty()

    fun activeConversation(): SupaConversation? =
        cloudConversations.firstOrNull { it.id == activeConvId }

    fun openCloudChat(convId: String) {
        activeConvId = convId
        cloudConversations =
            cloudConversations.map { if (it.id == convId) it.copy(unreadCount = 0) else it }
        open("对话")
        viewModelScope.launch {
            SupabaseStore.clearUnread(convId)
            SupabaseStore.fetchMessages(convId).onSuccess { list ->
                if (list.isNotEmpty()) {
                    cloudMessages = cloudMessages + (convId to list)
                }
            }
        }
    }

    fun pollActiveConversation() {
        val convId = activeConvId
        if (!SupabaseStore.isConfigured || !SupabaseStore.isAuthenticated || convId.isBlank()) return
        viewModelScope.launch {
            SupabaseStore.fetchMessages(convId).onSuccess { list ->
                if (list.isNotEmpty()) {
                    cloudMessages = cloudMessages + (convId to list)
                }
            }
            SupabaseStore.fetchConversations().onSuccess { convs ->
                if (convs.isNotEmpty()) {
                    cloudConversations =
                        convs.map { if (it.id == convId) it.copy(unreadCount = 0) else it }
                }
            }
        }
    }

    fun openVisitTrialChat(card: SupaVisitCard) {
        val uid = SupabaseStore.currentUserId.ifBlank { return }
        val suf = uid.take(8)
        val convId = "conv_trial_${suf}_${card.targetUserId.removePrefix("usr_")}"
        val existing =
            cloudConversations.firstOrNull {
                it.kind == "pet_trial" && it.peerUserId == card.targetUserId
            }
        val targetConvId = existing?.id ?: convId
        val conv =
            existing
                ?: SupaConversation(
                    id = targetConvId,
                    kind = "pet_trial",
                    ownerUserId = uid,
                    peerUserId = card.targetUserId,
                    title = card.targetPetName,
                    subtitle = "AI 试聊 · ${card.targetNickname}的宠物",
                    avatarKey = "visitor_${card.avatarSlot}",
                    avatarSlot = card.avatarSlot,
                    topic = card.topic,
                    unreadCount = 0,
                    lastMessagePreview = card.targetReply,
                )
        cloudVisitCards =
            cloudVisitCards.map { if (it.id == card.id) it.copy(status = "tried") else it }
        if (existing == null) {
            cloudConversations = listOf(conv) + cloudConversations
        }
        val seedMsg =
            if (cloudMessages[targetConvId].isNullOrEmpty()) {
                SupaMessage(
                    id = "msg_seed_${System.currentTimeMillis()}",
                    conversationId = targetConvId,
                    senderId = card.targetUserId,
                    senderName = card.targetPetName,
                    isMine = false,
                    content = "你好呀！我是${card.targetNickname}的宠物${card.targetPetName}～刚才和${data.pet}聊到「${card.topic}」：${card.targetReply}",
                    placeRef = card.spotPlace.takeIf { it.isNotBlank() },
                )
            } else null
        if (seedMsg != null) {
            cloudMessages = cloudMessages + (targetConvId to listOf(seedMsg))
        }
        activeConvId = targetConvId
        open("对话")
        viewModelScope.launch {
            SupabaseStore.updateVisitCardStatus(card.id, "tried")
            if (existing == null) {
                SupabaseStore.upsertConversation(conv)
            }
            if (seedMsg != null) {
                SupabaseStore.insertMessage(seedMsg)
            }
        }
    }

    fun skipVisitCard(card: SupaVisitCard) {
        cloudVisitCards =
            cloudVisitCards.map { if (it.id == card.id) it.copy(status = "skipped") else it }
        viewModelScope.launch { SupabaseStore.updateVisitCardStatus(card.id, "skipped") }
    }

    fun unlockRealChat(trialConv: SupaConversation) {
        val uid = SupabaseStore.currentUserId.ifBlank { return }
        val peerId = trialConv.peerUserId ?: return
        val existing = cloudConversations.firstOrNull { it.kind == "direct" && it.peerUserId == peerId }
        if (existing != null) {
            back()
            openCloudChat(existing.id)
            return
        }
        val peerUser = cloudUsers.firstOrNull { it.id == peerId }
        val dmId = "conv_dm_${uid.take(8)}_${peerId.removePrefix("usr_")}"
        val peerName = peerUser?.nickname ?: trialConv.subtitle.substringAfter("· ").removeSuffix("的宠物")
        val conv =
            SupaConversation(
                id = dmId,
                kind = "direct",
                ownerUserId = uid,
                peerUserId = peerId,
                title = peerName,
                subtitle = "真人好友 · ${peerUser?.homeCity ?: "西安"}",
                avatarKey = peerUser?.avatarKey ?: trialConv.avatarKey,
                avatarSlot = trialConv.avatarSlot,
                topic = trialConv.topic,
                unreadCount = 0,
                lastMessagePreview = "双方宠物牵线成功，已解锁真人聊天！",
            )
        val greeting =
            SupaMessage(
                id = "msg_dm_${System.currentTimeMillis()}",
                conversationId = dmId,
                senderId = peerId,
                senderName = peerName,
                isMine = false,
                content = "哈喽！听说我们家宠物聊得超投缘，我也一直想去逛「${trialConv.topic}」，周末方便的话可以交流一下路线～",
            )
        cloudConversations = listOf(conv) + cloudConversations
        cloudMessages = cloudMessages + (dmId to listOf(greeting))
        hint("已解锁与 $peerName 的真人聊天")
        back()
        openCloudChat(dmId)
        viewModelScope.launch {
            SupabaseStore.upsertConversation(conv)
            SupabaseStore.insertMessage(greeting)
        }
    }

    fun sendCloudMessage(
        text: String,
        placeRef: String? = null,
        planRef: String? = null,
        audioUrl: String = "",
    ) {
        val uid = SupabaseStore.currentUserId.ifBlank { return }
        val conv = activeConversation() ?: return
        val msgId = "msg_${System.currentTimeMillis()}_${(100..999).random()}"
        val localMsg =
            SupaMessage(
                id = msgId,
                conversationId = conv.id,
                senderId = uid,
                senderName = data.user,
                isMine = true,
                content = text,
                placeRef = placeRef,
                planRef = planRef,
                audioUrl = audioUrl,
            )
        appendLocalMessage(conv.id, localMsg)

        viewModelScope.launch {
            val finalAudio =
                if (audioUrl.isNotBlank() && !audioUrl.startsWith("http")) {
                    SupabaseStore.uploadFile("voice-media", audioUrl, "audio/wav").getOrDefault(audioUrl)
                } else audioUrl
            val finalMsg = localMsg.copy(audioUrl = finalAudio)
            if (finalAudio != audioUrl) {
                cloudMessages =
                    cloudMessages +
                        (conv.id to
                            cloudMessages[conv.id].orEmpty().map {
                                if (it.id == msgId) finalMsg else it
                            })
            }
            SupabaseStore.sendMessageViaServer(finalMsg)
                .onSuccess {
                    // If Realtime is temporarily reconnecting, do a one-shot sync to pull any immediate server response
                    if (!realtimeConnected && conv.kind != "companion" && conv.kind != "pet_trial") {
                        delay(500)
                        pollActiveConversation()
                    }
                }
                .onFailure {
                    // Fallback direct insert so user message is never lost
                    val ok = SupabaseStore.insertMessage(finalMsg)
                    if (!ok) hint("发送失败，请检查网络连接")
                }

            // M6: Real DeepSeek streaming response for companion & pet_trial conversations
            if (conv.kind == "companion" || conv.kind == "pet_trial") {
                aiStreamingConvId = conv.id
                aiStreamingText = ""
                SupabaseStore.streamAiChat(conv.id, text) { delta ->
                    viewModelScope.launch {
                        if (aiStreamingConvId == conv.id) {
                            aiStreamingText += delta
                        }
                    }
                }.onSuccess { resp ->
                    val aiMsg =
                        resp.message
                            ?: SupaMessage(
                                id = "msg_ai_${System.currentTimeMillis()}",
                                conversationId = conv.id,
                                senderId = if (conv.kind == "pet_trial") (conv.peerUserId ?: "ai_peer") else "ai_${uid.take(8)}",
                                senderName = conv.title,
                                isMine = false,
                                content = resp.reply,
                                placeRef = resp.placeRef,
                            )
                    if (aiMsg.content.isNotBlank()) {
                        appendLocalMessage(conv.id, aiMsg)
                    }
                    if (conv.kind == "companion" && ("碎碎念" in text || "整理" in text)) {
                        distillMemoriesNow()
                    }
                }.onFailure { err ->
                    hint(err.message ?: "DeepSeek 暂时响应较慢，请稍后再试")
                }
                if (aiStreamingConvId == conv.id) {
                    aiStreamingConvId = ""
                    aiStreamingText = ""
                }
            }
        }
    }

    private fun appendLocalMessage(convId: String, msg: SupaMessage) {
        val cur = cloudMessages[convId].orEmpty()
        if (cur.none { it.id == msg.id }) {
            cloudMessages = cloudMessages + (convId to (cur + msg))
        }
        cloudConversations =
            cloudConversations
                .map {
                    if (it.id == convId) {
                        it.copy(
                            lastMessagePreview =
                                if (it.kind == "group" && !msg.isMine) "${msg.senderName}：${msg.content}"
                                else msg.content,
                            lastMessageAt = "",
                        )
                    } else it
                }
                .sortedByDescending { it.id == convId || it.kind == "companion" }
    }

    // M4.3 Follows, Peer Profile, Direct & Group Management
    fun isFollowing(targetUserId: String): Boolean =
        allFollows.any { it.followerId == authUserId && it.followeeId == targetUserId }

    fun followerCount(userId: String): Int = allFollows.count { it.followeeId == userId }

    fun followingCount(userId: String): Int = allFollows.count { it.followerId == userId }

    fun toggleFollow(targetUserId: String) {
        if (authUserId.isBlank() || targetUserId.isBlank() || targetUserId == authUserId) return
        val next = !isFollowing(targetUserId)
        allFollows =
            if (next) allFollows + SupaFollow(authUserId, targetUserId)
            else allFollows.filterNot { it.followerId == authUserId && it.followeeId == targetUserId }
        viewModelScope.launch {
            SupabaseStore.setFollow(targetUserId, next)
            hint(if (next) "已关注该旅友" else "已取消关注")
        }
    }

    fun openPeerProfile(userId: String) {
        if (userId.isBlank() || userId == authUserId) return
        viewingPeerId = userId
        open("旅友主页")
    }

    fun startDirectChatWith(peerUserId: String) {
        if (peerUserId.isBlank() || peerUserId == authUserId) return
        viewModelScope.launch {
            SupabaseStore.startDirectChat(peerUserId)
                .onSuccess { conv ->
                    if (cloudConversations.none { it.id == conv.id }) {
                        cloudConversations = listOf(conv) + cloudConversations
                    }
                    openCloudChat(conv.id)
                }
                .onFailure { hint(it.message ?: "发起私聊失败") }
        }
    }

    fun createGroupChat(name: String, memberIds: List<String>, topic: String = "") {
        viewModelScope.launch {
            SupabaseStore.createGroup(name.trim(), memberIds, topic.trim())
                .onSuccess { conv ->
                    cloudConversations = listOf(conv) + cloudConversations.filterNot { it.id == conv.id }
                    val allIds = (listOf(authUserId) + memberIds).distinct()
                    groupMembersByConv =
                        groupMembersByConv +
                            (conv.id to allIds.map { SupaGroupMember(conv.id, it, if (it == authUserId) "owner" else "member") })
                    hint("群聊「${conv.title}」创建成功")
                    openCloudChat(conv.id)
                }
                .onFailure { hint(it.message ?: "创建群聊失败") }
        }
    }

    fun inviteToGroup(convId: String, memberIds: List<String>) {
        if (memberIds.isEmpty()) return
        viewModelScope.launch {
            SupabaseStore.addGroupMembers(convId, memberIds)
                .onSuccess {
                    val existing = groupMembersByConv[convId].orEmpty()
                    val added = memberIds.filter { id -> existing.none { it.userId == id } }.map { SupaGroupMember(convId, it, "member") }
                    val updated = existing + added
                    groupMembersByConv = groupMembersByConv + (convId to updated)
                    cloudConversations =
                        cloudConversations.map {
                            if (it.id == convId) it.copy(subtitle = "${updated.size}人旅友群") else it
                        }
                    hint("已邀请 ${memberIds.size} 位旅友入群")
                    if (!realtimeConnected) pollActiveConversation()
                }
                .onFailure { hint(it.message ?: "邀请失败") }
        }
    }

    fun renameGroupChat(convId: String, newName: String) {
        val clean = newName.trim()
        if (clean.length < 2) return
        viewModelScope.launch {
            SupabaseStore.renameGroup(convId, clean)
                .onSuccess {
                    cloudConversations = cloudConversations.map { if (it.id == convId) it.copy(title = clean) else it }
                    hint("群名已修改为「$clean」")
                }
                .onFailure { hint(it.message ?: "修改群名失败") }
        }
    }

    fun clearChatHistory(convId: String) {
        viewModelScope.launch {
            if (SupabaseStore.clearConversationMessages(convId)) {
                cloudMessages = cloudMessages + (convId to emptyList())
                cloudConversations =
                    cloudConversations.map {
                        if (it.id == convId) it.copy(lastMessagePreview = "聊天记录已清空") else it
                    }
                hint("已清空该会话记录")
            }
        }
    }

    fun leaveGroupChat(convId: String) {
        viewModelScope.launch {
            if (SupabaseStore.deleteConversation(convId)) {
                cloudConversations = cloudConversations.filterNot { it.id == convId }
                cloudMessages = cloudMessages - convId
                back()
                hint("已退出群聊")
            }
        }
    }

    // M4.4 Post Comments
    fun loadPostComments(postId: String) {
        if (postId.isBlank() || commentsLoadingPostId == postId) return
        viewModelScope.launch {
            commentsLoadingPostId = postId
            SupabaseStore.fetchPostComments(postId).onSuccess { list ->
                postComments = postComments + (postId to list)
            }
            if (commentsLoadingPostId == postId) commentsLoadingPostId = ""
        }
    }

    fun addPostComment(postId: String, content: String) {
        val clean = content.trim()
        if (clean.isBlank() || authUserId.isBlank()) return
        val cmt =
            SupaComment(
                id = "cmt_${System.currentTimeMillis()}_${(100..999).random()}",
                postId = postId,
                authorId = authUserId,
                authorName = data.user,
                authorAvatarKey = "art_me",
                authorAvatarUrl = data.avatarUrl,
                content = clean,
            )
        handleRealtimeComment(cmt)
        viewModelScope.launch {
            val ok = SupabaseStore.insertComment(cmt)
            if (!ok) hint("评论发送失败，请稍后重试")
        }
    }

    fun deletePostComment(postId: String, commentId: String) {
        postComments =
            postComments + (postId to postComments[postId].orEmpty().filterNot { it.id == commentId })
        cloudPosts =
            cloudPosts.map {
                if (it.id == postId) it.copy(commentCount = (it.commentCount - 1).coerceAtLeast(0)) else it
            }
        viewModelScope.launch { SupabaseStore.deleteComment(commentId) }
    }

    fun toggleLike(e: Entry) {
        val nextActive = e.id !in data.likes
        val delta = if (nextActive) 1 else -1
        save(data.copy(likes = data.likes.flip(e.id)))
        cloudPosts =
            cloudPosts.map { p ->
                if (p.id == e.id) p.copy(likes = (p.likes.coerceAtLeast(0) + delta).coerceAtLeast(0)) else p
            }
        viewModelScope.launch { SupabaseStore.setInteraction(e.id, "like", nextActive) }
    }

    fun toggleSave(e: Entry) {
        val nextActive = e.id !in data.saved
        val delta = if (nextActive) 1 else -1
        save(data.copy(saved = data.saved.flip(e.id)))
        cloudPosts =
            cloudPosts.map { p ->
                if (p.id == e.id) p.copy(bookmarkCount = (p.bookmarkCount + delta).coerceAtLeast(0)) else p
            }
        viewModelScope.launch { SupabaseStore.setInteraction(e.id, "save", nextActive) }
    }

    fun publishNote(note: Entry, syncMemory: Boolean) {
        val uid = SupabaseStore.currentUserId
        val d = data
        val normalized =
            note.copy(
                authorId = uid,
                coverKey = note.coverKey.ifBlank { keyForDrawable(note.image) },
            )
        save(
            d.copy(
                notes = listOf(normalized) + d.notes.filterNot { it.id == normalized.id },
            )
        )
        if (syncMemory) {
            addMemory("笔记 · ${normalized.tag}", "note")
        }
        if (normalized.public) {
            cloudPosts = listOf(normalized) + cloudPosts.filterNot { it.id == normalized.id }
        }
        if (uid.isBlank()) return
        viewModelScope.launch {
            val uploadedPhotos =
                normalized.photos.map { path ->
                    if (path.startsWith("http")) path
                    else SupabaseStore.uploadFile("post-images", path, "image/jpeg").getOrDefault("")
                }.filter { it.isNotBlank() }

            val cloudNote =
                if (uploadedPhotos.isNotEmpty()) normalized.copy(photos = uploadedPhotos)
                else normalized
            if (uploadedPhotos.isNotEmpty()) {
                save(data.copy(notes = data.notes.map { if (it.id == cloudNote.id) cloudNote else it }))
                if (cloudNote.public) {
                    cloudPosts = cloudPosts.map { if (it.id == cloudNote.id) cloudNote else it }
                }
            }
            val ok =
                SupabaseStore.insertPost(
                    SupaPost(
                        id = cloudNote.id,
                        authorId = uid,
                        authorName = cloudNote.author,
                        title = cloudNote.title,
                        place = cloudNote.place.ifBlank { "旅行笔记" },
                        city = cloudNote.city,
                        tag = cloudNote.tag,
                        body = cloudNote.body,
                        address = cloudNote.address,
                        district = cloudNote.district,
                        coverKey = cloudNote.coverKey,
                        photos = uploadedPhotos,
                        lat = cloudNote.lat,
                        lng = cloudNote.lng,
                        isPublic = cloudNote.public,
                        likeCount = 0,
                    )
                )
            if (ok) {
                hint(
                    if (uploadedPhotos.isNotEmpty()) "笔记与 ${uploadedPhotos.size} 张实图已上传云端"
                    else "笔记已同步到 Supabase 云端"
                )
            }
        }
    }

    fun toggleNotePublic(e: Entry) {
        val nextPublic = !e.public
        val updated = e.copy(public = nextPublic)
        save(data.copy(notes = data.notes.map { if (it.id == e.id) updated else it }))
        cloudPosts =
            if (nextPublic) listOf(updated) + cloudPosts.filterNot { it.id == e.id }
            else cloudPosts.filterNot { it.id == e.id }
        viewModelScope.launch { SupabaseStore.updatePostPublic(e.id, nextPublic) }
    }

    fun savePlanToCloud(p: Plan) {
        val uid = SupabaseStore.currentUserId
        val planId = p.id.ifBlank { "plan_${System.currentTimeMillis()}" }
        val resolved = p.resolvedStops()
        val stopNames = resolved.map { it.name }.ifEmpty { p.stopPlaces }
        val city = resolved.firstOrNull()?.city ?: places.getOrNull(p.stops.firstOrNull() ?: 0)?.city ?: "西安"
        val cover = p.coverKey.ifBlank { resolved.firstOrNull()?.coverKey ?: "xian_sunset" }
        val enriched =
            p.copy(
                id = planId,
                stopPlaces = stopNames,
                stopDetails = resolved,
                coverKey = cover,
            )
        val idx = data.plans.indexOfFirst { it.id == planId }
        val nextPlans =
            if (idx >= 0) data.plans.toMutableList().apply { set(idx, enriched) }
            else data.plans + enriched
        save(data.copy(plans = nextPlans))
        if (uid.isBlank()) return
        viewModelScope.launch {
            SupabaseStore.upsertPlan(
                SupaPlan(
                    id = planId,
                    ownerUserId = uid,
                    title = enriched.title,
                    city = city,
                    dates = enriched.dates,
                    status = enriched.status,
                    days = enriched.days,
                    stopPlaces = stopNames,
                    stopsDetail = resolved,
                    coverKey = cover,
                )
            )
        }
    }

    fun updateProfile(user: String, bio: String, pet: String, avatarUrl: String = data.avatarUrl) {
        save(data.copy(user = user, bio = bio, pet = pet, avatarUrl = avatarUrl))
        viewModelScope.launch { SupabaseStore.updateProfile(user, bio, pet, avatarUrl) }
    }

    fun uploadCustomAvatar(localFilePath: String) {
        viewModelScope.launch {
            hint("正在上传头像…")
            SupabaseStore.uploadFile("avatars", localFilePath, "image/jpeg")
                .onSuccess { url ->
                    updateProfile(data.user, data.bio, data.pet, url)
                    hint("头像已更新并同步云端")
                }
                .onFailure { err ->
                    hint(err.message ?: "头像上传失败")
                }
        }
    }

    fun updatePref(key: String, value: Float) {
        val nextPrefs = data.prefs + (key to value)
        save(data.copy(prefs = nextPrefs))
        viewModelScope.launch { SupabaseStore.upsertPreferences(nextPrefs, data.flags) }
    }

    fun flag(name: String, default: Boolean = false) = data.flags[name] ?: default

    fun toggle(name: String, value: Boolean) {
        val nextFlags = data.flags + (name to value)
        save(data.copy(flags = nextFlags))
        viewModelScope.launch { SupabaseStore.upsertPreferences(data.prefs, nextFlags) }
    }

    fun addMemory(content: String, source: String = "manual") {
        val clean = content.trim()
        if (clean.isBlank()) return
        val id = "mem_${System.currentTimeMillis()}_${(100..999).random()}"
        val uid = SupabaseStore.currentUserId
        cloudMemories = listOf(SupaMemory(id, uid, clean, source)) + cloudMemories
        save(data.copy(memories = listOf(clean) + data.memories))
        viewModelScope.launch { SupabaseStore.upsertMemory(id, clean, source) }
    }

    fun updateMemory(index: Int, content: String) {
        val clean = content.trim()
        if (clean.isBlank()) return
        val list = data.memories.toMutableList()
        if (index !in list.indices) return
        list[index] = clean
        save(data.copy(memories = list))
        val target = cloudMemories.getOrNull(index)
        if (target != null) {
            cloudMemories = cloudMemories.toMutableList().apply { set(index, target.copy(content = clean)) }
            viewModelScope.launch { SupabaseStore.upsertMemory(target.id, clean, target.source) }
        }
    }

    fun deleteMemoryAt(index: Int) {
        val list = data.memories.toMutableList()
        if (index !in list.indices) return
        list.removeAt(index)
        save(data.copy(memories = list))
        val target = cloudMemories.getOrNull(index)
        if (target != null) {
            cloudMemories = cloudMemories.toMutableList().apply { removeAt(index) }
            viewModelScope.launch { SupabaseStore.deleteMemory(target.id) }
        }
    }

    fun addMemo(text: String, audio: String = "") {
        val uid = SupabaseStore.currentUserId
        val id = "memo_${System.currentTimeMillis()}"
        val memo = Memo(now("MM.dd  HH:mm"), text, audio, synced = true, typed = audio.isEmpty(), id = id)
        save(data.copy(memos = listOf(memo) + data.memos))
        hint("已保存到私密碎碎念")
        if (uid.isBlank()) return
        viewModelScope.launch {
            val finalAudio =
                if (audio.isNotBlank() && !audio.startsWith("http")) {
                    SupabaseStore.uploadFile("voice-media", audio, "audio/wav").getOrDefault(audio)
                } else audio
            if (finalAudio != audio) {
                save(data.copy(memos = data.memos.map { if (it.id == id) it.copy(audio = finalAudio) else it }))
            }
            SupabaseStore.insertMemo(
                SupaMemo(
                    id = id,
                    userId = uid,
                    timeLabel = memo.time,
                    content = memo.text,
                    audioUrl = finalAudio,
                    synced = true,
                    typed = memo.typed,
                )
            )
        }
    }

    fun unSyncMemo(index: Int) {
        val list = data.memos.toMutableList()
        val m = list.getOrNull(index) ?: return
        list[index] = m.copy(synced = false)
        save(data.copy(memos = list))
        if (m.id.isNotBlank()) viewModelScope.launch { SupabaseStore.updateMemoSynced(m.id, false) }
    }

    fun deleteMemo(index: Int) {
        val list = data.memos.toMutableList()
        val m = list.getOrNull(index) ?: return
        list.removeAt(index)
        if (m.audio != "" && !m.audio.startsWith("http")) java.io.File(m.audio).delete()
        save(data.copy(memos = list))
        if (m.id.isNotBlank()) viewModelScope.launch { SupabaseStore.deleteMemo(m.id) }
    }

    fun hint(text: String) =
        Toast.makeText(getApplication<Application>(), text, Toast.LENGTH_SHORT).show()

    var tab by mutableIntStateOf(0)
    var asset by mutableIntStateOf(0)
    val stack = mutableStateListOf<String>()
    var sheet by mutableStateOf("")
    var selected by mutableStateOf(places.first())
    var plan by mutableIntStateOf(0)
    var room by mutableIntStateOf(-1)
    var progress by mutableStateOf("")
    var stage by mutableStateOf("")
    var draftStop by mutableStateOf<Int?>(null)

    fun open(page: String) {
        sheet = ""
        stack.add(page)
    }

    fun back() {
        if (sheet.isNotEmpty()) sheet = ""
        else if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
    }

    fun read(item: Entry) {
        selected = item
        open("日记")
    }

    fun chat(id: Int) {
        room = id
        val target =
            when (id) {
                -1 -> cloudConversations.firstOrNull { it.kind == "companion" }
                else -> cloudConversations.firstOrNull()
            }
        if (target != null) openCloudChat(target.id)
    }

    fun visit(intent: String) {
        sheet = ""
        if (progress.isNotEmpty()) return
        viewModelScope.launch {
            progress = "正在读取你的偏好记忆与雷区…"
            delay(350)
            progress = "DeepSeek 正在帮「${data.pet}」寻找同频旅友聊「$intent」…"
            SupabaseStore.generateVisitCard(intent)
                .onSuccess { resp ->
                    val card = resp.card
                    if (card != null) {
                        cloudVisitCards = listOf(card) + cloudVisitCards.filterNot { it.id == card.id }
                        stage = "回来啦！${data.pet} 和「${card.targetPetName}」超投缘（${card.matchBadge}）"
                        hint("串门完成（DeepSeek · ${resp.elapsedMs} ms）")
                    } else {
                        stage = "串门回来啦，刷新看看新卡片吧！"
                    }
                }
                .onFailure { err ->
                    hint(err.message ?: "串门失败，请稍后重试")
                    stage = "刚刚网络打了个盹，点我再出去串门吧！"
                }
            progress = ""
        }
    }
}

fun <T> Set<T>.flip(item: T) = if (item in this) this - item else this + item

fun Entry.stop() =
    places.indexOfFirst { it.place == place || place.contains(it.place) || it.place.contains(place) }
