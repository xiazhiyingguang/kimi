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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    val settings: TripSettings? = null,
    val coverKey: String = "",
) {
    fun resolvedStops(): List<PlanStop> {
        if (stopDetails.isNotEmpty()) return stopDetails.filter { it.dayIndex >= 0 }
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

    fun unplannedStops(): List<PlanStop> = stopDetails.filter { it.dayIndex == -1 }

    fun allStopsIncludingPool(): List<PlanStop> =
        if (stopDetails.isNotEmpty()) stopDetails else resolvedStops()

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
                        isIndoor = st.isIndoor == true,
                        isMeal = st.isMeal == true,
                        tip = st.tip,
                    )
                }
            PlannerDayDto(day = dIdx + 1, weekday = ((settings?.weekday ?: legacyWeekday(dates)) + dIdx) % 7, stops = stList)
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
                isIndoor = st.isIndoor == true,
                isMeal = st.isMeal == true,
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
    var incomingVisits by mutableStateOf<List<SupaVisitCard>>(emptyList())
    var incomingVisitError by mutableStateOf("")
    var socialOpening by mutableStateOf(false)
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
    private var routeLoadingKeys by mutableStateOf<Set<String>>(emptySet())
    private var routeGeneration = 0
    private val planWriteMutex = Mutex()
    private var planRevision = 0L
    private val pendingPlanMutations = mutableMapOf<String, Long>()
    fun isRouteLoading(key: String): Boolean = key in routeLoadingKeys
    var draftCity by mutableStateOf("")
    var draftEntry by mutableStateOf<Entry?>(null)
    var draftTemplateStops by mutableStateOf<List<PlanStop>>(emptyList())
    var draftTemplateTitle by mutableStateOf("")

    fun openCreateFromTemplate(title: String, templateStops: List<PlanStop>) {
        draftStop = null
        draftEntry = null
        draftCity = templateStops.firstOrNull()?.city.orEmpty().cityName()
        draftTemplateTitle = title
        draftTemplateStops = templateStops.distinctBy { it.name.trim() }
        open("创建计划")
    }

    // M7 Multi-Constraint Planner, Audit & Millisecond Local Repair state
    var planAudits by mutableStateOf<Map<String, PlannerAudit>>(emptyMap())
        private set
    var plannerBusy by mutableStateOf(false)
        private set
    var bannerPlanId by mutableStateOf("")
        private set
    var lastRepairBanner by mutableStateOf("")
        private set

    // M6 DeepSeek AI live streaming state
    var aiStreamingConvId by mutableStateOf("")
        private set
    var aiStreamingText by mutableStateOf("")
        private set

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

    private val auditsInFlight = mutableMapOf<String, kotlinx.coroutines.Job>()
    fun auditCurrentPlan(
        plan: Plan,
        silent: Boolean = true,
        mode: String = plan.settings?.mode ?: preferredTravelMode(),
        onDone: ((PlannerAudit) -> Unit)? = null,
    ) {
        if (plan.id.isBlank()) return
        auditsInFlight.remove(plan.id)?.cancel()
        if (plan.itineraryStopRefs().isEmpty()) {
            planAudits = planAudits - plan.id
            return
        }
        val job = viewModelScope.launch {
            SupabaseStore.auditPlan(
                daysPlan = plan.toPlannerDays(),
                flags = plan.settings?.flags ?: data.flags,
                travelMode = mode,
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
        }
        auditsInFlight[plan.id] = job
        job.invokeOnCompletion { auditsInFlight.remove(plan.id, job) }
    }

    suspend fun confirmTrip(preview:TripPreview):Boolean {
        val uid=authUserId
        if(uid.isBlank()) return false
        val created=preview.plan
        val ok=SupabaseStore.upsertPlan(created.cloudRecord(uid))
        if(!ok || authUserId!=uid) return false
        val next=data.plans.filterNot { it.id==created.id } + created
        planRevision++
        save(data.copy(plans=next))
        plan=next.lastIndex
        preview.audit?.let {planAudits=planAudits+(created.id to it)}
        return true
    }

    private var plannerRequestCount = 0

    private fun beginPlannerRequest() {
        plannerRequestCount++
        plannerBusy = true
    }

    private fun endPlannerRequest() {
        plannerRequestCount = (plannerRequestCount - 1).coerceAtLeast(0)
        plannerBusy = plannerRequestCount > 0
    }

    fun smartReschedulePlan(plan: Plan, mode: String = plan.settings?.mode ?: preferredTravelMode(),
                            onDone: (Plan, PlannerAudit?) -> Unit = { _, _ -> }) {
        val originals = plan.itineraryStopRefs().map { it.identity.copy(dayIndex = it.day + 1) }
        if (originals.isEmpty()) return
        viewModelScope.launch {
            beginPlannerRequest()
            try {
                SupabaseStore.generateSmartPlan(
                    city = originals.first().city.ifBlank { "西安" }, days = plan.days.coerceAtLeast(1),
                    candidateStops = originals, flags = plan.settings?.flags ?: data.flags,
                    travelMode = mode, autoFill = false, startWeekday = plan.settings?.weekday ?: legacyWeekday(plan.dates),
                    ensureMeals = true,
                ).onSuccess { resp ->
                    if (data.plans.firstOrNull { it.id == plan.id } != plan) {
                        hint("行程已经变化，请重新发起智能重排")
                        return@onSuccess
                    }
                    val rescheduled = mergePlannerSchedule(flattenPlannerDays(resp.daysPlan), originals, requireAllOriginals = true)
                    val before = planAudits[plan.id]
                    val after = resp.audit
                    if (after == null || after.hardCount > 0 || (before != null && after.score <= before.score) ||
                        rescheduled == null || resp.daysPlan.map { it.day }.sorted() != (1..plan.days.coerceAtLeast(1)).toList()) {
                        hint("没有找到更合适的安排，已保留原行程")
                        return@onSuccess
                    }
                    val updated = plan.withItineraryRecords(rescheduled + plan.itineraryPoolStops().map { it.copy(dayIndex = -1) })
                    savePlanToCloud(updated)
                    planAudits = planAudits + (updated.id to after)
                    bannerPlanId = updated.id
                    lastRepairBanner = "智能重排完成（${resp.elapsedMs} ms · 体检 ${resp.score} 分）"
                    hint(lastRepairBanner)
                    onDone(updated, after)
                }.onFailure { err ->
                    hint(err.message ?: "智能重排失败")
                }
            } finally { endPlannerRequest() }
        }
    }

    fun previewRepairDay(
        plan: Plan,
        targetDay: Int,
        scenario: String,
        mode: String = plan.settings?.mode ?: preferredTravelMode(),
        targetStopName: String? = null,
        newStop: PlanStop? = null,
        delayMinutes: Int = 90,
        onResult: (Result<PlannerRepairResp>) -> Unit,
    ) = viewModelScope.launch {
        beginPlannerRequest()
        try {
            val res = SupabaseStore.repairPlanDay(
                daysPlan = plan.toPlannerDays(), targetDay = targetDay, scenario = scenario,
                targetStopName = targetStopName, newStop = newStop, delayMinutes = delayMinutes,
                flags = plan.settings?.flags ?: data.flags, travelMode = mode,
            )
            if (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == true) onResult(res)
        } finally { endPlannerRequest() }
    }

    fun applyRepairResult(plan: Plan, resp: PlannerRepairResp, targetDay: Int, addedStop: PlanStop? = null): Boolean {
        if (data.plans.firstOrNull { it.id == plan.id } != plan) {
            hint("行程已变化，请重新计算调整方案")
            return false
        }
        val audit = resp.audit
        if (audit == null || audit.hardCount > 0 || audit.score < (planAudits[plan.id]?.score ?: 0)) {
            hint("调整会引入冲突或降低评分，已保留原行程")
            return false
        }
        // A local repair can never overwrite other days, their notes, bookings or costs.
        val updated = plan.mergeLocalRepair(targetDay, resp.daysPlan, addedStop)
        if (updated == null) {
            hint("调整结果与目标天数不符，已保留原行程")
            return false
        }
        savePlanToCloud(updated)
        planAudits = planAudits + (updated.id to audit)
        val summary = resp.diff?.summary ?: "局部修复已应用"
        bannerPlanId = updated.id
        lastRepairBanner = "⚡ ${resp.elapsedMs} ms · $summary"
        hint("已应用局部修复（耗时 ${resp.elapsedMs} ms）")
        return true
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
        if (routeCache.containsKey(key) || isRouteLoading(key)) return
        val generation = routeGeneration
        routeLoadingKeys = routeLoadingKeys + key
        viewModelScope.launch {
            try {
                SupabaseStore.computeBatchRoute(stops, mode).onSuccess { res ->
                    if (routeGeneration == generation) routeCache = routeCache + (key to res)
                }
            } finally {
                if (routeGeneration == generation) routeLoadingKeys = routeLoadingKeys - key
            }
        }
    }

    fun routeKey(stops: List<PlanStop>, mode: String): String =
        mode + "|" + stops.joinToString(";") { "%.4f,%.4f:%s".format(java.util.Locale.US, it.lat, it.lng, it.legMode) }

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
        incomingVisits = emptyList()
        incomingVisitError = ""
        cloudConversations = emptyList()
        cloudMessages = emptyMap()
        cloudMemories = emptyList()
        allFollows = emptyList()
        groupMembersByConv = emptyMap()
        postComments = emptyMap()
        auditsInFlight.values.toList().forEach { it.cancel() }
        planAudits = emptyMap()
        routeCache = emptyMap()
        routeLoadingKeys = emptySet()
        routeGeneration++
        planRevision++
        pendingPlanMutations.clear()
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
        val snapshotUserId = SupabaseStore.currentUserId
        val snapshotRevision = planRevision
        val pendingAtStart = pendingPlanMutations.keys.toSet()
        viewModelScope.launch {
            cloudSyncing = true
            val res = SupabaseStore.fetchSnapshot()
            res.onSuccess { snap ->
                if (SupabaseStore.currentUserId != snapshotUserId) return@onSuccess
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
                refreshIncomingVisits()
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
                            stops = stopIndices,
                            dates = sp.dates,
                            status = sp.status,
                            days = sp.days,
                            id = sp.id,
                            stopPlaces = sp.stopPlaces,
                            stopDetails = sp.stopsDetail.map {it.copy(tripSettings=null)},
                            settings = sp.stopsDetail.firstOrNull()?.tripSettings,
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
                val protectedIds = pendingAtStart + pendingPlanMutations.keys
                val syncedPlans = if (planRevision != snapshotRevision) cur.plans else
                    cloudPlans.filterNot { it.id in protectedIds } + cur.plans.filter { it.id in protectedIds }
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
                        plans = syncedPlans,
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

    fun refreshIncomingVisits() {
        val uid = SupabaseStore.currentUserId
        if (uid.isBlank()) return
        viewModelScope.launch {
            SupabaseStore.fetchIncomingVisits()
                .onSuccess { if (SupabaseStore.currentUserId == uid) { incomingVisits = it; incomingVisitError = "" } }
                .onFailure { if (SupabaseStore.currentUserId == uid) incomingVisitError = it.message ?: "读取来访记录失败" }
        }
    }

    fun openVisitTrialChat(card: SupaVisitCard) {
        if (socialOpening) return
        viewModelScope.launch {
            socialOpening = true
            try {
                SupabaseStore.startVisitTrial(card.id)
                    .onSuccess { conv ->
                        cloudVisitCards = cloudVisitCards.map { if (it.id == card.id) it.copy(status = "tried") else it }
                        cloudConversations = listOf(conv) + cloudConversations.filterNot { it.id == conv.id }
                        sheet = ""
                        openCloudChat(conv.id)
                    }
                    .onFailure { hint(it.message ?: "试聊创建失败") }
            } finally { socialOpening = false }
        }
    }

    fun skipVisitCard(card: SupaVisitCard) {
        cloudVisitCards =
            cloudVisitCards.map { if (it.id == card.id) it.copy(status = "skipped") else it }
        viewModelScope.launch { SupabaseStore.updateVisitCardStatus(card.id, "skipped") }
    }

    fun unlockRealChat(trialConv: SupaConversation) {
        if (socialOpening) return
        viewModelScope.launch {
            socialOpening = true
            try {
                SupabaseStore.unlockTrial(trialConv.id)
                    .onSuccess { conv ->
                        cloudConversations = listOf(conv) + cloudConversations.filterNot { it.id == conv.id }
                        back()
                        openCloudChat(conv.id)
                        hint("双宠破冰简报已准备好")
                    }
                    .onFailure { hint(it.message ?: "真人聊天解锁失败") }
            } finally { socialOpening = false }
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
                    if (conv.kind == "pet_trial") {
                        cloudMessages = cloudMessages + (conv.id to cloudMessages[conv.id].orEmpty().filterNot { it.id == msgId })
                        hint(it.message ?: "试聊发送失败")
                        return@launch
                    }
                    // Fallback direct insert so user message is never lost
                    val ok = SupabaseStore.insertMessage(finalMsg)
                    if (!ok) hint("发送失败，请检查网络连接")
                }

            // M6: Real DeepSeek streaming response for companion & pet_trial conversations
            if (conv.kind == "companion" || conv.kind == "pet_trial") {
                aiStreamingConvId = conv.id
                aiStreamingText = ""
                val activePlanId =
                    data.plans.getOrNull(plan)?.id
                        ?: data.plans.lastOrNull { it.status != "已完成" }?.id
                        ?: data.plans.firstOrNull()?.id.orEmpty()
                SupabaseStore.streamAiChat(conv.id, text, activePlanId) { delta ->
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

    fun deleteNote(e: Entry) {
        save(data.copy(notes = data.notes.filterNot { it.id == e.id }))
        cloudPosts = cloudPosts.filterNot { it.id == e.id }
        viewModelScope.launch {
            SupabaseStore.deletePost(e.id)
            hint("笔记已删除")
        }
    }

    fun savePlanToCloud(p: Plan) {
        val uid = SupabaseStore.currentUserId
        val planId = p.id.ifBlank { "plan_${System.currentTimeMillis()}" }
        val allDetails = p.allStopsIncludingPool()
        val resolved = p.resolvedStops()
        val stopNames = if (p.stopDetails.isNotEmpty()) resolved.map { it.name } else resolved.map { it.name }.ifEmpty { p.stopPlaces }
        val cover = p.coverKey.ifBlank { resolved.firstOrNull()?.coverKey ?: "xian_sunset" }
        val enriched =
            p.copy(
                id = planId,
                stopPlaces = stopNames,
                stopDetails = allDetails,
                coverKey = cover,
            )
        val idx = data.plans.indexOfFirst { it.id == planId }
        val nextPlans =
            if (idx >= 0) data.plans.toMutableList().apply { set(idx, enriched) }
            else data.plans + enriched
        planRevision++
        val version = planRevision
        if (uid.isNotBlank()) pendingPlanMutations[planId] = version
        save(data.copy(plans = nextPlans))
        if (uid.isBlank()) return
        viewModelScope.launch {
            planWriteMutex.withLock {
                if (SupabaseStore.currentUserId != uid || pendingPlanMutations[planId] != version) return@withLock
                if (runCatching { SupabaseStore.upsertPlan(enriched.cloudRecord(uid)) }.getOrDefault(false)) {
                    if (pendingPlanMutations[planId] == version) pendingPlanMutations.remove(planId)
                } else hint("行程已更新到本机，云端同步失败")
            }
        }
    }

    fun deletePlan(p: Plan) {
        val uid = SupabaseStore.currentUserId
        val nextPlans = data.plans.filterNot { it.id == p.id }
        planRevision++
        val version = planRevision
        if (uid.isNotBlank() && p.id.isNotBlank()) pendingPlanMutations[p.id] = version
        save(data.copy(plans = nextPlans))
        planAudits = planAudits - p.id
        if (bannerPlanId == p.id) {
            bannerPlanId = ""
            lastRepairBanner = ""
        }
        if (plan >= nextPlans.size) plan = (nextPlans.size - 1).coerceAtLeast(0)
        viewModelScope.launch {
            planWriteMutex.withLock {
                if (uid.isNotBlank() && SupabaseStore.currentUserId == uid && p.id.isNotBlank() && pendingPlanMutations[p.id] == version) {
                    if (runCatching { SupabaseStore.deletePlan(p.id) }.getOrDefault(false)) {
                        if (pendingPlanMutations[p.id] == version) pendingPlanMutations.remove(p.id)
                    } else hint("行程已在本机删除，云端同步失败")
                }
            }
            hint("已删除计划「${p.title}」")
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

    private val preferencesSync = Mutex()

    private fun syncPreferences() {
        val uid = SupabaseStore.currentUserId
        if (uid.isBlank()) return
        viewModelScope.launch {
            preferencesSync.withLock {
                if (SupabaseStore.currentUserId != uid) return@withLock
                if (!runCatching { SupabaseStore.upsertPreferences(data.prefs, data.flags) }.getOrDefault(false)) {
                    hint("偏好和权限尚未同步，请检查网络后重新设置")
                }
            }
        }
    }

    fun updatePref(key: String, value: Float) {
        val nextPrefs = data.prefs + (key to value)
        save(data.copy(prefs = nextPrefs))
        syncPreferences()
    }

    fun flag(name: String, default: Boolean = false) = data.flags[name] ?: default

    fun toggle(name: String, value: Boolean) {
        val nextFlags = data.flags + (name to value)
        save(data.copy(flags = nextFlags))
        syncPreferences()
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
        else if (stack.isNotEmpty()) {
            if (stack.removeAt(stack.lastIndex) == "创建计划") {
                draftStop = null
                draftEntry = null
                draftCity = ""
            }
        }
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

    fun visit(intent: String, planId: String? = null) {
        sheet = ""
        if (progress.isNotEmpty()) return
        viewModelScope.launch {
            progress = "正在读取偏好记忆、雷区与同行旅友…"
            val ticker = launch {
                delay(1200)
                progress = "第 1 轮：${data.pet} 正在核对旅行节奏与任务…"
                delay(2400)
                progress = "第 2 轮：正在交流公开私藏地点与兴趣…"
                delay(2400)
                progress = "第 3 轮：正在确认避坑边界并生成串门战报…"
            }
            try {
                SupabaseStore.generateVisitCard(intent, planId)
                    .onSuccess { resp ->
                        val card = resp.card
                        if (card != null) {
                            cloudVisitCards = listOf(card) + cloudVisitCards.filterNot { it.id == card.id }
                            stage = "回来啦！${data.pet} 和「${card.targetPetName}」完成了 3 轮试探（${card.matchBadge}）"
                            hint("串门完成（DeepSeek · ${resp.elapsedMs} ms）")
                        } else {
                            stage = "串门回来啦，刷新看看新卡片吧！"
                        }
                    }
                    .onFailure { err ->
                        hint(err.message ?: "串门失败，请稍后重试")
                        stage = err.message?.takeIf { it.isNotBlank() } ?: "刚刚网络打了个盹，点我再出去串门吧！"
                    }
            } finally {
                ticker.cancel()
                progress = ""
            }
        }
    }
}

fun <T> Set<T>.flip(item: T) = if (item in this) this - item else this + item

fun Entry.stop() =
    places.indexOfFirst { it.place == place || place.contains(it.place) || it.place.contains(place) }
