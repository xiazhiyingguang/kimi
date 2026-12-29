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
    @kotlinx.serialization.Transient val createdEpochMs: Long = 0L,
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

private fun parseIsoMillis(iso: String): Long {
    if (iso.isBlank()) return 0L
    return runCatching { java.time.OffsetDateTime.parse(iso).toInstant().toEpochMilli() }
        .recoverCatching { java.time.Instant.parse(iso).toEpochMilli() }
        .getOrDefault(0L)
}

/** 西安同城精选补充点位：云端同城帖不足时合并进探索流，自动与已有同地点帖子去重 */
private fun xianExploreSeeds(now: Long = System.currentTimeMillis()): List<Entry> {
    val hour = 3_600_000L
    return listOf(
        Entry(
            "别挤永宁门！含光门上城墙骑车更舒服", "西安城墙含光门", R.drawable.xian_sunset,
            "晚风", "避坑日记", 34.2505, 108.9285, body = "含光门入口人少不用排长队，傍晚骑车看日落不逆光，还能看城墙断面遗址。",
            id = "xian_seed_hanguangmen", likes = 312, bookmarkCount = 86, commentCount = 24,
            address = "碑林区环城西路南段", district = "碑林区", createdEpochMs = now - 5 * hour,
        ),
        Entry(
            "开元商城5楼免费拍钟楼全景", "钟楼", R.drawable.spot_datang,
            "橘子海", "避坑日记", 34.2615, 108.9425, body = "钟楼真不用买票登楼！开元商城5楼观景平台免费看全景，晚上七点半亮灯最好看。",
            id = "xian_seed_zhonglou", likes = 428, bookmarkCount = 134, commentCount = 51,
            address = "碑林区东大街南大街口", district = "碑林区", createdEpochMs = now - 1 * hour,
        ),
        Entry(
            "拐进西羊市巷子，避开主街溢价", "西羊市", R.drawable.spot_roujiamo,
            "辣椒小橘", "避坑日记", 34.2605, 108.9365, body = "回民街主街游客价不划算，拐进西羊市老巷子找本地排队的老店，人均30吃到撑。",
            id = "xian_seed_xiyangshi", likes = 365, bookmarkCount = 92, commentCount = 38,
            address = "莲湖区北院门西羊市", district = "莲湖区", createdEpochMs = now - 9 * hour,
        ),
        Entry(
            "城墙西北角的红墙白塔，下午四点光最好", "广仁寺", R.drawable.art_xian,
            "长安阿梨", "小众冷门", 34.2660, 108.9330, body = "西安唯一的藏传佛教寺院，红墙金顶配白塔非常出片，门口还有转经筒可以慢慢转。",
            id = "xian_seed_guangrensi", likes = 248, bookmarkCount = 64, commentCount = 15,
            address = "莲湖区西北一路152号", district = "莲湖区", createdEpochMs = now - 3 * hour,
        ),
        Entry(
            "小雁塔的午后树荫比大雁塔清净太多", "西安博物院（小雁塔）", R.drawable.spot_dayanta,
            "松果酱", "小众冷门", 34.2382, 108.9365, body = "免费预约入园，古槐树下听荐福寺钟声，博物院室内展馆凉快又好逛。",
            id = "xian_seed_xiaoyanta", likes = 219, bookmarkCount = 71, commentCount = 19,
            address = "碑林区友谊西路72号", district = "碑林区", createdEpochMs = now - 6 * hour,
        ),
        Entry(
            "老菜市场改的艺术街区，早市烟火气最浓", "建国门老菜场", R.drawable.spot_rooftop,
            "糯米团子", "小众冷门", 34.2555, 108.9685, body = "早上九点前去吃碗油茶麻花再逛文创小店，市集摊位颜色好看，随手拍都很生活。",
            id = "xian_seed_laocaichang", likes = 132, bookmarkCount = 38, commentCount = 11,
            address = "碑林区建国门信义巷5号", district = "碑林区", createdEpochMs = now - 2 * hour,
        ),
        Entry(
            "不夜城南边步行十分钟，曲江池吹风看晚霞", "曲江池遗址公园", R.drawable.spot_furong,
            "晚风", "夜游", 34.2050, 109.0020, body = "躲开不夜城主街人潮，沿湖步道看荷田和晚霞，傍晚去最舒服。",
            id = "xian_seed_qujiangchi", likes = 274, bookmarkCount = 58, commentCount = 16,
            address = "雁塔区曲江池西路", district = "雁塔区", createdEpochMs = now - 12 * hour,
        ),
        Entry(
            "丹凤门夜景免费看，别买电瓶车套票", "大明宫国家遗址公园", R.drawable.xian_sunset,
            "阿宇", "避坑日记", 34.2860, 108.9610, body = "丹凤门外广场免费看亮灯，中轴线傍晚散步视野开阔，园区很大不必买全程电瓶车。",
            id = "xian_seed_daminggong", likes = 198, bookmarkCount = 54, commentCount = 22,
            address = "新城区自强东路585号", district = "新城区", createdEpochMs = now - 20 * hour,
        ),
        Entry(
            "钟楼旁能听秦腔的老字号街区", "易俗社文化街区", R.drawable.spot_changan12,
            "阿宇", "室内避雨", 34.2618, 108.9495, body = "室内戏台和老字号的展馆都有空调，中午太热或下雨时来这里听一段秦腔正合适。",
            id = "xian_seed_yisushe", likes = 156, bookmarkCount = 41, commentCount = 12,
            address = "新城区西一路282号", district = "新城区", createdEpochMs = now - 4 * hour,
        ),
        Entry(
            "小寨商圈旁的千年古寺，闹中取静", "大兴善寺", R.drawable.spot_dayanta,
            "桃子汽水", "小众冷门", 34.2235, 108.9465, body = "免费免预约，进门能领三支清香，逛完正好去旁边小寨吃饭。",
            id = "xian_seed_daxingshansi", likes = 175, bookmarkCount = 47, commentCount = 9,
            address = "雁塔区兴善寺西街55号", district = "雁塔区", createdEpochMs = now - 16 * hour,
        ),
        Entry(
            "比回民街清净的老街，梧桐树下喝茶", "湘子庙街", R.drawable.spot_coffee,
            "松果酱", "小众冷门", 34.2526, 108.9402, body = "湘子庙旁边的小路有不少独立咖啡馆和旧书店，下午晒着太阳发发呆很舒服。",
            id = "xian_seed_xiangzimiao", likes = 96, bookmarkCount = 29, commentCount = 8,
            address = "碑林区湘子庙街", district = "碑林区", createdEpochMs = now - 7 * hour,
        ),
        Entry(
            "碑林旁边的笔墨纸砚老街，十点前最清净", "书院门", R.drawable.art_cafe,
            "长安阿梨", "小众冷门", 34.2518, 108.9415, body = "清晨十点开铺前人少，适合慢慢看手艺人写扇面、挑一本碑帖做伴手礼。",
            id = "xian_seed_shuyuanmen", likes = 88, bookmarkCount = 25, commentCount = 6,
            address = "碑林区书院门步行街", district = "碑林区", createdEpochMs = now - 28 * hour,
        ),
    )
}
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
    private val chatStorage = app.getSharedPreferences("buddy_chat_cache_v1", 0)
    private val encounterStorage = app.getSharedPreferences("buddy_pet_encounters_v1", 0)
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
    var localSeedPosts by mutableStateOf(xianExploreSeeds())
        private set
    var cloudVisitCards by mutableStateOf<List<SupaVisitCard>>(emptyList())
    var incomingVisits by mutableStateOf<List<SupaVisitCard>>(emptyList())
    var incomingVisitError by mutableStateOf("")
    var liveEncounter by mutableStateOf(LiveEncounterState())
        private set
    var petEncounters by mutableStateOf<Map<String, PetEncounterRecord>>(emptyMap())
        private set
    var strollAnecdotes by mutableStateOf<List<PetStrollAnecdote>>(emptyList())
        private set
    var unseenOrganicVisits by mutableIntStateOf(0)
        private set
    private var lastAutoStrollMillis = 0L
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
            if (aiStreamingSources.isNotEmpty()) {
                messageWebSources = messageWebSources + (msg.id to aiStreamingSources)
            }
            aiStreamingConvId = ""
            aiStreamingText = ""
            aiStreamingStage = ""
            aiStreamingSources = emptyList()
        }
        val current = cloudMessages[msg.conversationId].orEmpty()
        val sameContentDup =
            current.any {
                it.id == msg.id ||
                    (it.isMine == msg.isMine && it.content.trim() == msg.content.trim() && it.id.startsWith("msg_ai_"))
            }
        if (!sameContentDup) {
            cloudMessages = cloudMessages + (msg.conversationId to (current + msg))
            persistChatCache()
        } else if (current.none { it.id == msg.id }) {
            // Replace optimistic local AI row with confirmed server row while preserving its web sources!
            val oldLocal = current.firstOrNull { it.isMine == msg.isMine && it.content.trim() == msg.content.trim() }
            if (oldLocal != null) {
                messageWebSources[oldLocal.id]?.let { srcs ->
                    messageWebSources = messageWebSources + (msg.id to srcs)
                }
                cloudMessages =
                    cloudMessages + (msg.conversationId to current.map { if (it.id == oldLocal.id) msg else it })
                persistChatCache()
            }
        }
        val viewingThisRoom = stack.lastOrNull() == "对话" && activeConvId == msg.conversationId
        cloudConversations =
            cloudConversations
                .map { c ->
                    if (c.id == msg.conversationId) {
                        val preview =
                            cleanWpPreview(
                                if (c.kind == "group" && !msg.isMine) "${msg.senderName}：${msg.content}"
                                else msg.content,
                            )
                        val nextUnread =
                            if (viewingThisRoom || msg.isMine) 0 else (c.unreadCount + 1)
                        c.copy(
                            lastMessagePreview = preview,
                            lastMessageAt = msg.createdAt.ifBlank { c.lastMessageAt },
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

    // M6 DeepSeek AI live streaming + web search + persistent chat cache state
    var aiStreamingConvId by mutableStateOf("")
        private set
    var aiStreamingText by mutableStateOf("")
        private set
    var aiStreamingStage by mutableStateOf("")
        private set
    var aiStreamingSources by mutableStateOf<List<WebSource>>(emptyList())
        private set
    var aiWebSearchEnabled by mutableStateOf(storage.getBoolean("ai_web_search", true))
        private set
    var aiFocusPlanId by mutableStateOf("")
    var messageWebSources by mutableStateOf<Map<String, List<WebSource>>>(emptyMap())
        private set

    fun toggleAiWebSearch() {
        aiWebSearchEnabled = !aiWebSearchEnabled
        storage.edit().putBoolean("ai_web_search", aiWebSearchEnabled).apply()
        hint(if (aiWebSearchEnabled) "已开启 AI 实时联网搜索" else "已关闭 AI 联网搜索")
    }

    private fun mergeConversationMessages(
        local: List<SupaMessage>,
        remote: List<SupaMessage>,
    ): List<SupaMessage> {
        if (local.isEmpty()) return remote
        if (remote.isEmpty()) return local
        val remoteIds = remote.mapTo(HashSet()) { it.id }
        val remoteContentKeys = remote.mapTo(HashSet()) { "${it.isMine}|${it.content.trim()}" }
        // Preserve any local messages (especially AI replies) not yet returned by cloud so outputs NEVER vanish!
        val localOnly =
            local.filter { lm ->
                lm.id !in remoteIds && "${lm.isMine}|${lm.content.trim()}" !in remoteContentKeys
            }
        if (localOnly.isEmpty()) return remote
        return (remote + localOnly).sortedBy { m ->
            m.createdAt.ifBlank {
                // Local messages created with msg_<millis>_... or msg_ai_<millis>_... preserve chronological order
                val ts = Regex("""(\d{13})""").find(m.id)?.groupValues?.get(1)?.toLongOrNull()
                if (ts != null) java.time.Instant.ofEpochMilli(ts).toString() else "9999"
            }
        }
    }

    private fun persistChatCache() {
        val uid = authUserId.ifBlank { SupabaseStore.currentUserId }
        if (uid.isBlank()) return
        runCatching {
            val trimmed = cloudMessages.mapValues { (_, list) -> list.takeLast(160) }
            val trimmedSources =
                messageWebSources.entries.toList().takeLast(120).associate { it.key to it.value }
            chatStorage
                .edit()
                .putString("msgs_$uid", codec.encodeToString(trimmed))
                .putString("srcs_$uid", codec.encodeToString(trimmedSources))
                .apply()
        }
    }

    private fun persistEncounters() {
        val uid = authUserId.ifBlank { SupabaseStore.currentUserId }
        if (uid.isBlank()) return
        runCatching {
            encounterStorage
                .edit()
                .putString("enc_$uid", codec.encodeToString(petEncounters))
                .putString("anec_$uid", codec.encodeToString(strollAnecdotes.take(6)))
                .apply()
        }
    }

    private fun restoreEncounters(uid: String) {
        if (uid.isBlank()) return
        runCatching {
            val rawEnc = encounterStorage.getString("enc_$uid", "").orEmpty()
            if (rawEnc.isNotBlank()) {
                petEncounters = codec.decodeFromString<Map<String, PetEncounterRecord>>(rawEnc)
            }
            val rawAnec = encounterStorage.getString("anec_$uid", "").orEmpty()
            if (rawAnec.isNotBlank()) {
                strollAnecdotes = codec.decodeFromString<List<PetStrollAnecdote>>(rawAnec)
            }
        }
    }

    private fun recordEncounterFromCard(card: SupaVisitCard) {
        val peerId = card.targetUserId.ifBlank { return }
        val existing = petEncounters[peerId]
        val next =
            PetEncounterRecord(
                peerUserId = peerId,
                peerNickname = card.targetNickname,
                peerPetName = card.targetPetName,
                avatarSlot = card.avatarSlot,
                encounterCount = (existing?.encounterCount ?: 0) + 1,
                lastSpot = card.spotPlace.ifBlank { card.topic },
                lastSummary = card.recommendation.ifBlank { card.targetReply }.take(60),
                lastMetMillis = System.currentTimeMillis(),
            )
        petEncounters = petEncounters + (peerId to next)
        persistEncounters()
    }

    fun isReturningPeer(peerUserId: String): Boolean =
        (petEncounters[peerUserId]?.encounterCount ?: 0) > 1

    fun clearUnseenOrganicVisits() {
        unseenOrganicVisits = 0
    }

    fun dismissAnecdote(id: String) {
        strollAnecdotes = strollAnecdotes.filterNot { it.id == id }
        persistEncounters()
    }

    fun returningPetUpdates(): List<PetFriendUpdate> {
        val upcomingCities =
            data.plans
                .filter { it.status != "已完成" }
                .mapNotNull { pl ->
                    pl.resolvedStops().firstOrNull()?.city?.cityName()?.takeIf { it.isNotBlank() }
                        ?: pl.title.substringBefore(" ·").cityName().takeIf { it.isNotBlank() }
                }
                .toSet()
        return OrganicVisitFormatter.buildReturningUpdates(
            records = petEncounters.values.toList(),
            publicPosts = cloudPosts,
            upcomingCities = upcomingCities,
            myPet = data.pet,
        )
    }

    private fun restoreChatCache(uid: String) {
        if (uid.isBlank()) return
        runCatching {
            val rawMsgs = chatStorage.getString("msgs_$uid", "").orEmpty()
            if (rawMsgs.isNotBlank()) {
                val cached = codec.decodeFromString<Map<String, List<SupaMessage>>>(rawMsgs)
                if (cached.isNotEmpty()) {
                    cloudMessages =
                        cached.mapValues { (convId, list) ->
                            mergeConversationMessages(cloudMessages[convId].orEmpty(), list)
                        }
                }
            }
            val rawSrcs = chatStorage.getString("srcs_$uid", "").orEmpty()
            if (rawSrcs.isNotBlank()) {
                val cachedSrcs = codec.decodeFromString<Map<String, List<WebSource>>>(rawSrcs)
                if (cachedSrcs.isNotEmpty()) {
                    messageWebSources = cachedSrcs + messageWebSources
                }
            }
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
                        hint("新记住了 ${resp.addedMemories.size} 条旅行偏好记忆")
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
            restoreChatCache(authUserId)
            restoreEncounters(authUserId)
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
                    restoreChatCache(session.userId)
                    restoreEncounters(session.userId)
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
        liveEncounter = LiveEncounterState()
        petEncounters = emptyMap()
        strollAnecdotes = emptyList()
        unseenOrganicVisits = 0
        cloudConversations = emptyList()
        cloudMessages = emptyMap()
        messageWebSources = emptyMap()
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
        aiStreamingStage = ""
        aiStreamingSources = emptyList()
        aiFocusPlanId = ""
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
                            createdEpochMs = parseIsoMillis(p.createdAt),
                        )
                    }
                cloudPosts = mappedPosts.filter { it.public }
                cloudVisitCards = snap.visitCards
                // Seed encounter memory from existing cards so returning friends are immediately recognized
                if (snap.visitCards.isNotEmpty()) {
                    val seeded = petEncounters.toMutableMap()
                    snap.visitCards.groupBy { it.targetUserId }.forEach { (pid, list) ->
                        val latest = list.first()
                        val cur = seeded[pid]
                        if (cur == null || list.size > cur.encounterCount) {
                            seeded[pid] =
                                PetEncounterRecord(
                                    peerUserId = pid,
                                    peerNickname = latest.targetNickname,
                                    peerPetName = latest.targetPetName,
                                    avatarSlot = latest.avatarSlot,
                                    encounterCount = maxOf(list.size, cur?.encounterCount ?: 1),
                                    lastSpot = latest.spotPlace.ifBlank { latest.topic },
                                    lastSummary = latest.recommendation.ifBlank { latest.targetReply }.take(60),
                                    lastMetMillis = cur?.lastMetMillis ?: System.currentTimeMillis(),
                                )
                        }
                    }
                    petEncounters = seeded
                    persistEncounters()
                }
                refreshIncomingVisits()
                cloudConversations = snap.conversations
                val remoteByConv = snap.messages.groupBy { it.conversationId }
                val allConvIds = (cloudMessages.keys + remoteByConv.keys)
                cloudMessages =
                    allConvIds.associateWith { cid ->
                        mergeConversationMessages(cloudMessages[cid].orEmpty(), remoteByConv[cid].orEmpty())
                    }
                persistChatCache()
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
                        memories = if (snap.memories.isNotEmpty()) snap.memories.map { it.content.trim() }.filter { it.isNotBlank() }.distinct() else cur.memories.distinct(),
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
        val existing = minePublic + base
        // 同城精选点位与云端已有帖子按地点名去重后补入，使西安首页稳定在 20 个左右
        val extraSeeds =
            localSeedPosts.filter { seed ->
                seed.city == "西安" &&
                    existing.none { ex ->
                        ex.city.cityName() == "西安" &&
                            (ex.place == seed.place ||
                                (seed.place.length >= 3 && ex.place.isNotBlank() && ex.place.contains(seed.place)) ||
                                (ex.place.length >= 3 && seed.place.contains(ex.place)))
                    }
            }
        return (minePublic + base + extraSeeds).distinctBy { it.id }
    }

    fun allKnownEntries(): List<Entry> =
        (data.notes + cloudPosts + localSeedPosts + places).distinctBy { it.id }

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
                val merged = mergeConversationMessages(cloudMessages[convId].orEmpty(), list)
                if (merged.isNotEmpty()) {
                    cloudMessages = cloudMessages + (convId to merged)
                    persistChatCache()
                }
            }
        }
    }

    fun pollActiveConversation() {
        val convId = activeConvId
        if (!SupabaseStore.isConfigured || !SupabaseStore.isAuthenticated || convId.isBlank()) return
        viewModelScope.launch {
            SupabaseStore.fetchMessages(convId).onSuccess { list ->
                val merged = mergeConversationMessages(cloudMessages[convId].orEmpty(), list)
                if (merged.isNotEmpty()) {
                    cloudMessages = cloudMessages + (convId to merged)
                    persistChatCache()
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
        val conv = activeConversation() ?: return
        if (conv.kind == "companion" && aiStreamingConvId == conv.id) {
            hint("上一条还在回复中，请稍等片刻再发")
            return
        }
        val uid = SupabaseStore.currentUserId.ifBlank { return }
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
                createdAt = java.time.Instant.now().toString(),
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
                        persistChatCache()
                        hint(it.message ?: "试聊发送失败")
                        return@launch
                    }
                    // Fallback direct insert so user message is never lost
                    val ok = SupabaseStore.insertMessage(finalMsg)
                    if (!ok) hint("发送失败，请检查网络连接")
                }

            // M6: Real DeepSeek streaming response + Live Web Search + Guaranteed Persistence
            if (conv.kind == "companion" || conv.kind == "pet_trial") {
                aiStreamingConvId = conv.id
                aiStreamingText = ""
                aiStreamingSources = emptyList()
                val activePlanObj =
                    aiFocusPlanId.takeIf { it.isNotBlank() }?.let { fid -> data.plans.firstOrNull { it.id == fid } }
                        ?: data.plans.getOrNull(plan)
                        ?: data.plans.lastOrNull { it.status != "已完成" }
                        ?: data.plans.firstOrNull()
                val cityHint =
                    detectedCity.ifBlank {
                        activePlanObj?.resolvedStops()?.firstOrNull()?.city.orEmpty().cityName()
                            .ifBlank { "西安" }
                    }

                // 联网检索已收归服务端按需触发：手机端不再逐条爬 Bing/百科网页，也不再本地拼接上下文
                aiStreamingStage = "青团正在思考…"

                // 只把结构化行程快照通过独立字段传给服务端；userText 保持用户原话，避免污染历史与触发误绑定
                val planSnapshot =
                    if (conv.kind == "companion" && activePlanObj != null && aiFocusPlanId.isNotBlank()) {
                        val dayLines =
                            (0 until activePlanObj.days.coerceAtLeast(1)).mapNotNull { dIdx ->
                                val ds = activePlanObj.stopsForDay(dIdx)
                                if (ds.isEmpty()) null
                                else "第${dIdx + 1}天：" + ds.joinToString(" → ") { st ->
                                    val tm = if (st.startTime.isNotBlank()) "${st.startTime} " else ""
                                    "$tm${st.name}"
                                }
                            }.joinToString("；")
                        "《${activePlanObj.title}》（日期：${activePlanObj.dates}，共${activePlanObj.days}天；$dayLines）".take(1800)
                    } else ""

                val streamedBuf = StringBuilder()
                SupabaseStore.streamAiChat(
                    conversationId = conv.id,
                    userText = text,
                    activePlanId = if (aiFocusPlanId.isNotBlank()) activePlanObj?.id.orEmpty() else "",
                    webSearch = aiWebSearchEnabled,
                    cityHint = cityHint,
                    planSnapshot = planSnapshot,
                    userLat = userLat,
                    userLng = userLng,
                ) { delta ->
                    streamedBuf.append(delta)
                    viewModelScope.launch {
                        if (aiStreamingConvId == conv.id) {
                            aiStreamingText += delta
                        }
                    }
                }.onSuccess { resp ->
                    val finalContent = resp.message?.content?.takeIf { it.isNotBlank() }
                        ?: resp.reply.takeIf { it.isNotBlank() }
                        ?: streamedBuf.toString()
                    val nowIso = java.time.Instant.now().toString()
                    val aiMsg =
                        resp.message?.let { m ->
                            if (m.createdAt.isBlank()) m.copy(createdAt = nowIso) else m
                        }
                            ?: SupaMessage(
                                id = "msg_ai_${System.currentTimeMillis()}_${(100..999).random()}",
                                conversationId = conv.id,
                                senderId = if (conv.kind == "pet_trial") (conv.peerUserId ?: uid) else "ai_${uid.take(8)}",
                                senderName = conv.title,
                                isMine = false,
                                content = finalContent,
                                placeRef = resp.placeRef,
                                createdAt = nowIso,
                            )
                    if (aiMsg.content.isNotBlank()) {
                        appendLocalMessage(conv.id, aiMsg)
                        // Cloud backfill: if Edge Function didn't return a persisted DB row, persist directly to Supabase too!
                        if (resp.message == null) {
                            val ok = SupabaseStore.insertMessage(aiMsg)
                            if (!ok && aiMsg.senderId != uid) {
                                SupabaseStore.insertMessage(aiMsg.copy(senderId = uid, isMine = false))
                            }
                        }
                    }
                    if (conv.kind == "companion" && ("碎碎念" in text || "整理" in text)) {
                        distillMemoriesNow()
                    }
                }.onFailure { err ->
                    // Even if stream interrupted halfway, save partial text so user doesn't lose what was already generated!
                    val partial = streamedBuf.toString().trim()
                    if (partial.isNotBlank()) {
                        val fallbackMsg =
                            SupaMessage(
                                id = "msg_ai_${System.currentTimeMillis()}_${(100..999).random()}",
                                conversationId = conv.id,
                                senderId = if (conv.kind == "pet_trial") (conv.peerUserId ?: uid) else "ai_${uid.take(8)}",
                                senderName = conv.title,
                                isMine = false,
                                content = partial,
                                createdAt = java.time.Instant.now().toString(),
                            )
                        appendLocalMessage(conv.id, fallbackMsg)
                        val ok = SupabaseStore.insertMessage(fallbackMsg)
                        if (!ok && fallbackMsg.senderId != uid) {
                            SupabaseStore.insertMessage(fallbackMsg.copy(senderId = uid, isMine = false))
                        }
                    }
                    hint(err.message ?: "响应有点慢，请稍后再试")
                }
                if (aiStreamingConvId == conv.id) {
                    aiStreamingConvId = ""
                    aiStreamingText = ""
                    aiStreamingStage = ""
                    aiStreamingSources = emptyList()
                }
            }
        }
    }

    private fun appendLocalMessage(convId: String, msg: SupaMessage) {
        val cur = cloudMessages[convId].orEmpty()
        val existingIdx =
            cur.indexOfFirst {
                it.id == msg.id ||
                    (!msg.isMine && !it.isMine && it.content.trim() == msg.content.trim() && it.id.startsWith("msg_ai_"))
            }
        val nextList =
            if (existingIdx >= 0) cur.mapIndexed { idx, old -> if (idx == existingIdx) msg else old }
            else cur + msg
        cloudMessages = cloudMessages + (convId to nextList)
        persistChatCache()
        cloudConversations =
            cloudConversations
                .map {
                    if (it.id == convId) {
                        it.copy(
                            lastMessagePreview =
                                cleanWpPreview(
                                    if (it.kind == "group" && !msg.isMine) "${msg.senderName}：${msg.content}"
                                    else msg.content,
                                ),
                            lastMessageAt = msg.createdAt.ifBlank { it.lastMessageAt },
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
                persistChatCache()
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
                persistChatCache()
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
        localSeedPosts =
            localSeedPosts.map { p ->
                if (p.id == e.id) p.copy(likes = (p.likes.coerceAtLeast(0) + delta).coerceAtLeast(0)) else p
            }
        if (cloudPosts.any { it.id == e.id }) {
            viewModelScope.launch { SupabaseStore.setInteraction(e.id, "like", nextActive) }
        }
    }

    fun openSpotIcebreaker(card: SupaVisitCard) {
        if (socialOpening) return
        val spot = card.spotPlace.ifBlank { card.topic }.trim()
        viewModelScope.launch {
            socialOpening = true
            try {
                SupabaseStore.startVisitTrial(card.id)
                    .onSuccess { conv ->
                        cloudVisitCards = cloudVisitCards.map { if (it.id == card.id) it.copy(status = "tried") else it }
                        cloudConversations = listOf(conv) + cloudConversations.filterNot { it.id == conv.id }
                        sheet = ""
                        openCloudChat(conv.id)
                        if (spot.isNotBlank()) {
                            delay(260)
                            sendCloudMessage("嗨 ${card.targetPetName}，我也挺想去「$spot」的！你们主人的真实体验怎么样，有没有避坑建议？")
                        }
                    }
                    .onFailure { hint(it.message ?: "试聊创建失败") }
            } finally { socialOpening = false }
        }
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
        if (nextActive && e.place.isNotBlank()) {
            maybeTriggerOrganicStroll(
                intent = "刚收藏了${e.city}的${e.place}，看看附近有没有同频旅友",
                planId = null,
                sceneHint = "看到你收藏了「${e.place}」",
            )
        }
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
        val isNewPlan = idx < 0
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
                    if (isNewPlan && enriched.status != "已完成") {
                        val city = resolved.firstOrNull()?.city?.cityName().orEmpty().ifBlank { enriched.title.substringBefore(" ·").cityName() }
                        maybeTriggerOrganicStroll(
                            intent = "刚规划了${city.ifBlank { "新一趟" }}出行，顺路看看有没有同频搭子",
                            planId = planId,
                            sceneHint = "听说你刚排好「${enriched.title}」",
                        )
                    }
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

    fun chatWithPlan(planId: String) {
        openCompanionChat(focusPlanId = planId)
    }

    // AI 聊天「改行程预览卡」状态：以 AI 消息 id 为 key，支持应用、撤销和忽略
    var appliedAiChangeIds by mutableStateOf(setOf<String>())
        private set
    var dismissedAiChangeIds by mutableStateOf(setOf<String>())
        private set
    var aiChangeScoreChanges by mutableStateOf<Map<String, Pair<Int, Int>>>(emptyMap())
        private set
    private val aiChangeUndoPlans = mutableMapOf<String, Plan>()

    fun toggleDismissAiChange(messageId: String) {
        if (messageId.isBlank()) return
        dismissedAiChangeIds =
            if (messageId in dismissedAiChangeIds) dismissedAiChangeIds - messageId else dismissedAiChangeIds + messageId
    }

    fun applyAiTripChange(messageId: String, change: WpTripChange) {
        if (messageId.isBlank() || change.items.isEmpty()) return
        val plan =
            data.plans.firstOrNull { it.id == change.planId }
                ?: data.plans.firstOrNull { it.id == aiFocusPlanId }
        if (plan == null) {
            hint("未找到目标行程，可能已被删除")
            return
        }
        val beforeScore = planAudits[plan.id]?.score
        aiChangeUndoPlans[messageId] = plan
        val updated = applyWpTripChange(plan, change)
        savePlanToCloud(updated)
        appliedAiChangeIds = appliedAiChangeIds + messageId
        dismissedAiChangeIds = dismissedAiChangeIds - messageId
        if (beforeScore != null) {
            auditCurrentPlan(updated, silent = true) { after ->
                aiChangeScoreChanges = aiChangeScoreChanges + (messageId to (beforeScore to after.score))
            }
        }
        hint("已应用到《${plan.title}》，可随时撤销")
    }

    fun undoAiTripChange(messageId: String) {
        val prev = aiChangeUndoPlans[messageId]
        if (prev == null) {
            hint("暂无可恢复的修改前版本")
            return
        }
        savePlanToCloud(prev)
        appliedAiChangeIds = appliedAiChangeIds - messageId
        aiChangeScoreChanges = aiChangeScoreChanges - messageId
        auditCurrentPlan(prev, silent = true)
        hint("已撤销，恢复原行程")
    }

    fun chat(id: Int) {
        room = id
        if (id == -1) {
            openCompanionChat(focusPlanId = "")
            return
        }
        val target = cloudConversations.firstOrNull { it.kind != "companion" }
        if (target != null) openCloudChat(target.id)
    }

    /** 可靠打开专属 AI 会话：本地没有时先拉云端，仍没有则由服务端创建，绝不回退打开陌生人的会话 */
    fun openCompanionChat(focusPlanId: String = "") {
        val existing = cloudConversations.firstOrNull { it.kind == "companion" }
        if (existing != null) {
            aiFocusPlanId = focusPlanId
            openCloudChat(existing.id)
            return
        }
        hint("正在准备专属 AI 会话…")
        viewModelScope.launch {
            SupabaseStore.fetchConversations().getOrNull()?.let { list ->
                cloudConversations = (list + cloudConversations).distinctBy { it.id }
            }
            val found = cloudConversations.firstOrNull { it.kind == "companion" }
                ?: SupabaseStore.ensureCompanionConversation().getOrNull()?.let { conv ->
                    cloudConversations = (listOf(conv) + cloudConversations).distinctBy { it.id }
                    conv
                }
            if (found != null) {
                aiFocusPlanId = focusPlanId
                openCloudChat(found.id)
            } else {
                hint("AI 会话初始化失败，请检查网络后重试")
            }
        }
    }

    fun maybeTriggerOrganicStroll(intent: String, planId: String? = null, sceneHint: String = "") {
        if (!SupabaseStore.isAuthenticated || progress.isNotEmpty()) return
        val now = System.currentTimeMillis()
        if (now - lastAutoStrollMillis < 180_000L) return // 3 分钟节流，自然不打扰
        val pendingCount = cloudVisitCards.count { it.status == "pending" }
        if (pendingCount >= 3) return
        lastAutoStrollMillis = now
        stage = "${sceneHint.ifBlank { "刚有新灵感" }}，${data.pet}正趁你忙顺路去溜达一圈…"
        visit(intent = intent, planId = planId, background = true)
    }

    fun visit(intent: String, planId: String? = null, background: Boolean = false) {
        sheet = ""
        if (progress.isNotEmpty()) return
        viewModelScope.launch {
            progress = "${data.pet}正背上小包出门溜达…"
            liveEncounter =
                LiveEncounterState(
                    active = true,
                    background = background,
                    statusLine = "${data.pet}正在附近街角与旅途中寻找气味相投的小伙伴…",
                )
            val ticker = launch {
                delay(1800)
                if (liveEncounter.active && liveEncounter.turns.isEmpty()) {
                    val nextLine = "${data.pet}闻到了熟悉的旅行气息，正凑过去打招呼…"
                    progress = nextLine
                    liveEncounter = liveEncounter.copy(statusLine = nextLine)
                }
                delay(2800)
                if (liveEncounter.active && liveEncounter.turns.isEmpty()) {
                    val nextLine = "${data.pet}正和偶遇的小旅宠轻松聊着私藏去处…"
                    progress = nextLine
                    liveEncounter = liveEncounter.copy(statusLine = nextLine)
                }
            }
            try {
                SupabaseStore.generateVisitCard(
                    intent = intent,
                    planId = planId,
                    onMatch = { preview ->
                        viewModelScope.launch {
                            val line =
                                if (preview.returning) "${data.pet}又碰到老朋友「${preview.targetPetName}」啦！"
                                else "${data.pet}在「${preview.spotPlace.ifBlank { "旅途中" }}」偶遇了「${preview.targetPetName}」"
                            progress = line
                            liveEncounter =
                                liveEncounter.copy(
                                    targetPetName = preview.targetPetName,
                                    targetNickname = preview.targetNickname,
                                    avatarSlot = preview.avatarSlot,
                                    spotLabel = preview.spotPlace,
                                    returning = preview.returning,
                                    statusLine = line,
                                )
                        }
                    },
                    onTurn = { turn, _ ->
                        viewModelScope.launch {
                            val nextTurns = liveEncounter.turns + turn
                            val line = "${data.pet}和「${liveEncounter.targetPetName.ifBlank { "新朋友" }}」正聊着「${turn.round.ifBlank { "旅行趣事" }}」…"
                            progress = line
                            liveEncounter = liveEncounter.copy(turns = nextTurns, statusLine = line)
                        }
                    },
                )
                    .onSuccess { resp ->
                        val card = resp.card
                        if (card != null) {
                            cloudVisitCards = listOf(card) + cloudVisitCards.filterNot { it.id == card.id }
                            recordEncounterFromCard(card)
                            val returning = isReturningPeer(card.targetUserId)
                            val story = OrganicVisitFormatter.organicStoryLead(card, data.pet, incoming = false, returning = returning)
                            stage = story
                            if (background && tab != 1) {
                                unseenOrganicVisits++
                                hint("${data.pet}溜达回来啦：偶遇「${card.targetPetName}」，去串门页看看明信片～")
                            } else {
                                hint("${data.pet}带回了一张新明信片")
                            }
                        } else {
                            stage = "${data.pet}溜达回来啦，快看看新明信片吧！"
                        }
                    }
                    .onFailure { err ->
                        val msg = err.message.orEmpty()
                        val anec = OrganicVisitFormatter.friendlyMismatchAnecdote(data.pet, msg, data.flags)
                        strollAnecdotes = (listOf(anec) + strollAnecdotes).take(4)
                        persistEncounters()
                        stage = anec.text
                        if (!background) {
                            hint("${data.pet}带回了一条溜达小记")
                        }
                    }
            } finally {
                ticker.cancel()
                progress = ""
                liveEncounter = LiveEncounterState()
            }
        }
    }
}

fun <T> Set<T>.flip(item: T) = if (item in this) this - item else this + item

fun Entry.stop() =
    places.indexOfFirst { it.place == place || place.contains(it.place) || it.place.contains(place) }
