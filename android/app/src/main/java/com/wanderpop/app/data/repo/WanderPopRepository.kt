package com.wanderpop.app.data.repo

import android.content.Context
import android.content.SharedPreferences
import com.wanderpop.app.data.local.AiAddedPlaceEntity
import com.wanderpop.app.data.local.CandidatePoiEntity
import com.wanderpop.app.data.local.ChecklistItemEntity
import com.wanderpop.app.data.local.RouteCacheEntity
import com.wanderpop.app.data.local.TripCommentEntity
import com.wanderpop.app.data.local.TripDao
import com.wanderpop.app.data.local.TripEntity
import com.wanderpop.app.data.local.TripEventEntity
import com.wanderpop.app.data.local.TripExpenseEntity
import com.wanderpop.app.data.model.AiSuggestedPoi
import com.wanderpop.app.data.model.ApiSettings
import com.wanderpop.app.data.model.BackendUser
import com.wanderpop.app.data.model.CandidatePoiUiModel
import com.wanderpop.app.data.model.ChatMessageUiModel
import com.wanderpop.app.data.model.ChatRoomUiModel
import com.wanderpop.app.data.model.ChecklistItemUiModel
import com.wanderpop.app.data.model.EventType
import com.wanderpop.app.data.model.FootprintCity
import com.wanderpop.app.data.model.PlazaMapPin
import com.wanderpop.app.data.model.PostComment
import com.wanderpop.app.data.model.RouteSegmentInfo
import com.wanderpop.app.data.model.SampleStop
import com.wanderpop.app.data.model.SettlementTransfer
import com.wanderpop.app.data.model.SpotBucket
import com.wanderpop.app.data.model.TripCommentUiModel
import com.wanderpop.app.data.model.TripEventUiModel
import com.wanderpop.app.data.model.TripExpenseUiModel
import com.wanderpop.app.data.model.TripMember
import com.wanderpop.app.data.model.TripUiModel
import com.wanderpop.app.data.model.UserProfileState
import com.wanderpop.app.data.model.UserPublicProfile
import com.wanderpop.app.data.model.VoteType
import com.wanderpop.app.data.remote.WanderPopApiClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

class WanderPopRepository(
    private val dao: TripDao,
    context: Context
) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("wanderpop_prefs", Context.MODE_PRIVATE)

    private val _userProfile = MutableStateFlow(loadUserProfile())
    val userProfile: StateFlow<UserProfileState> = _userProfile.asStateFlow()

    private val _spotBuckets = MutableStateFlow(SpatialSeedData.seedSpotBuckets())
    val spotBuckets: StateFlow<List<SpotBucket>> = _spotBuckets.asStateFlow()

    private val _plazaPins = MutableStateFlow(_spotBuckets.value.flatMap { it.posts })
    val plazaPins: StateFlow<List<PlazaMapPin>> = _plazaPins.asStateFlow()

    private fun syncFlatPinsFromBuckets() {
        _plazaPins.value = _spotBuckets.value.flatMap { it.posts }
    }

    private val _footprints = MutableStateFlow(seedFootprints())
    val footprints: StateFlow<List<FootprintCity>> = _footprints.asStateFlow()

    private val _followedAuthors = MutableStateFlow(setOf("长安阿梨", "桃子汽水", "阿宇", "糯米团子"))
    val followedAuthors: StateFlow<Set<String>> = _followedAuthors.asStateFlow()

    private val _apiSettings = MutableStateFlow(loadApiSettings())
    val apiSettings: StateFlow<ApiSettings> = _apiSettings.asStateFlow()

    private val _backendConnected = MutableStateFlow(false)
    val backendConnected: StateFlow<Boolean> = _backendConnected.asStateFlow()

    private val _backendUsers = MutableStateFlow(fallbackUsers())
    val backendUsers: StateFlow<List<BackendUser>> = _backendUsers.asStateFlow()

    private val _chatRooms = MutableStateFlow(fallbackChatRooms())
    val chatRooms: StateFlow<List<ChatRoomUiModel>> = _chatRooms.asStateFlow()

    private val _chatMessages = MutableStateFlow(fallbackChatMessages())
    val chatMessages: StateFlow<Map<String, List<ChatMessageUiModel>>> = _chatMessages.asStateFlow()

    private val _pinnedRoomIds = MutableStateFlow(
        (prefs.getString("pinned_rooms", "") ?: "").split("|").filter { it.isNotBlank() }.toSet()
    )
    val pinnedRoomIds: StateFlow<Set<String>> = _pinnedRoomIds.asStateFlow()

    private val _mutedRoomIds = MutableStateFlow(
        (prefs.getString("muted_rooms", "") ?: "").split("|").filter { it.isNotBlank() }.toSet()
    )
    val mutedRoomIds: StateFlow<Set<String>> = _mutedRoomIds.asStateFlow()

    private val _groupAnnouncements = MutableStateFlow<Map<String, String>>(emptyMap())
    val groupAnnouncements: StateFlow<Map<String, String>> = _groupAnnouncements.asStateFlow()

    // 毫秒级用户主页内存缓存（含过期时间），让点击他人头像 0ms 瞬开
    private val userProfileCache = ConcurrentHashMap<String, Pair<Long, UserPublicProfile>>()

    fun togglePinRoom(roomId: String) {
        _pinnedRoomIds.update { cur ->
            val next = if (roomId in cur) cur - roomId else cur + roomId
            prefs.edit().putString("pinned_rooms", next.joinToString("|")).apply()
            next
        }
    }

    fun toggleMuteRoom(roomId: String) {
        _mutedRoomIds.update { cur ->
            val next = if (roomId in cur) cur - roomId else cur + roomId
            prefs.edit().putString("muted_rooms", next.joinToString("|")).apply()
            next
        }
    }

    fun setGroupAnnouncement(roomId: String, text: String) {
        prefs.edit().putString("ann_$roomId", text.trim()).apply()
        _groupAnnouncements.update { it + (roomId to text.trim()) }
    }

    fun getGroupAnnouncement(roomId: String): String =
        _groupAnnouncements.value[roomId] ?: prefs.getString("ann_$roomId", "") ?: ""

    suspend fun clearChatMessages(roomId: String) {
        val token = authToken
        val baseUrl = _apiSettings.value.backendBaseUrl
        if (token != null && _backendConnected.value) {
            WanderPopApiClient.clearMessages(baseUrl, token, roomId)
        }
        _chatMessages.update { it + (roomId to emptyList()) }
        _chatRooms.update { list ->
            list.map { if (it.id == roomId) it.copy(lastMessage = "暂无聊天记录", lastSenderName = "", unreadCount = 0) else it }
        }
    }

    fun findBackendUserByNameOrId(nameOrId: String): BackendUser? {
        return _backendUsers.value.firstOrNull {
            it.id == nameOrId || it.nickname == nameOrId || it.username == nameOrId
        }
    }

    fun getCachedUserProfile(nameOrId: String): UserPublicProfile {
        val resolvedUser = findBackendUserByNameOrId(nameOrId)
        val cacheKey = resolvedUser?.id ?: nameOrId
        userProfileCache[cacheKey]?.second?.let { return it }

        val user = resolvedUser ?: BackendUser(
            id = nameOrId,
            username = "traveler",
            nickname = nameOrId,
            bio = "WanderPop 活跃旅友",
            homeCity = "西安"
        )
        val fps = user.footprints.ifEmpty { fallbackFootprintsFor(user) }
        val built = UserPublicProfile(user = user, followerCount = 12, followingCount = 6, footprints = fps)
        userProfileCache[user.id] = System.currentTimeMillis() to built
        return built
    }

    suspend fun refreshUserPublicProfileIfStale(nameOrId: String): UserPublicProfile? {
        val resolvedId = findBackendUserByNameOrId(nameOrId)?.id ?: nameOrId
        val cached = userProfileCache[resolvedId]
        val now = System.currentTimeMillis()
        // 若缓存中已有真实后端足迹且在 60 秒内，直接零请求命中缓存
        if (cached != null && now - cached.first < 60_000L && cached.second.footprints.isNotEmpty()) {
            return cached.second
        }
        if (!_backendConnected.value) return cached?.second
        val remote = WanderPopApiClient.fetchUserPublicProfile(_apiSettings.value.backendBaseUrl, resolvedId).getOrNull()
        if (remote != null) {
            userProfileCache[remote.user.id] = now to remote
        }
        return remote
    }

    private fun fallbackFootprintsFor(user: BackendUser): List<FootprintCity> = when (user.username) {
        "ali" -> listOf(
            FootprintCity("西安", "🏮", 34.2128, 108.9642, 12, emptyList()),
            FootprintCity("成都", "🐼", 30.6586, 104.0648, 3, emptyList()),
            FootprintCity("大理", "⛵", 25.7145, 100.1932, 2, emptyList())
        )
        "fox" -> listOf(
            FootprintCity("上海", "🌆", 31.2304, 121.4737, 6, emptyList()),
            FootprintCity("西安", "🏮", 34.2128, 108.9642, 3, emptyList()),
            FootprintCity("大理", "⛵", 25.7145, 100.1932, 1, emptyList()),
            FootprintCity("阿勒泰", "🌲", 48.5750, 87.4410, 1, emptyList())
        )
        "peach" -> listOf(
            FootprintCity("杭州", "🌿", 30.2741, 120.1551, 8, emptyList()),
            FootprintCity("厦门", "🌊", 24.4420, 118.1100, 3, emptyList()),
            FootprintCity("西安", "🏮", 34.2128, 108.9642, 2, emptyList()),
            FootprintCity("大理", "⛵", 25.7145, 100.1932, 1, emptyList())
        )
        "mochi" -> listOf(
            FootprintCity("北京", "🏛️", 39.9042, 116.4074, 5, emptyList()),
            FootprintCity("京都", "⛩️", 35.0116, 135.7681, 3, emptyList()),
            FootprintCity("西安", "🏮", 34.2128, 108.9642, 1, emptyList())
        )
        "azhe" -> listOf(
            FootprintCity("万宁", "🏄", 18.6221, 110.2035, 9, emptyList()),
            FootprintCity("厦门", "🌊", 24.4420, 118.1100, 3, emptyList()),
            FootprintCity("西安", "🏮", 34.2128, 108.9642, 2, emptyList())
        )
        else -> listOf(
            FootprintCity(user.homeCity.ifBlank { "西安" }, "📍", 34.2128, 108.9642, 3, emptyList()),
            FootprintCity("西安", "🏮", 34.2128, 108.9642, 2, emptyList())
        )
    }.distinctBy { it.cityName }

    private var authToken: String? = prefs.getString("auth_token", null)

    private fun loadUserProfile(): UserProfileState {
        val tagsRaw = prefs.getString("taste_tags", "必逛街区|宝藏小店|美食小巷") ?: ""
        return UserProfileState(
            userId = prefs.getString("user_id", "usr_bear") ?: "usr_bear",
            username = prefs.getString("username", "bear") ?: "bear",
            nickname = prefs.getString("nickname", "小熊漫游家") ?: "小熊漫游家",
            bio = prefs.getString("bio", "喜欢慢节奏街区探索与手账记录") ?: "",
            homeCity = prefs.getString("home_city", "西安") ?: "西安",
            avatarColorIndex = prefs.getInt("avatar_color_idx", 0),
            avatarUri = prefs.getString("avatar_uri", null),
            tasteTags = tagsRaw.split("|").filter { it.isNotBlank() }
        )
    }

    fun updateUserProfile(state: UserProfileState) {
        _userProfile.value = state
        prefs.edit()
            .putString("user_id", state.userId)
            .putString("username", state.username)
            .putString("nickname", state.nickname)
            .putString("bio", state.bio)
            .putString("home_city", state.homeCity)
            .putInt("avatar_color_idx", state.avatarColorIndex)
            .putString("avatar_uri", state.avatarUri)
            .putString("taste_tags", state.tasteTags.joinToString("|"))
            .apply()
    }

    suspend fun syncProfileToBackend(state: UserProfileState) {
        updateUserProfile(state)
        val token = authToken ?: return
        WanderPopApiClient.updateProfile(
            baseUrl = _apiSettings.value.backendBaseUrl,
            token = token,
            nickname = state.nickname,
            bio = state.bio,
            homeCity = state.homeCity,
            tasteTags = state.tasteTags
        )
    }

    suspend fun syncWithBackend() {
        val baseUrl = _apiSettings.value.backendBaseUrl
        val usersRes = WanderPopApiClient.fetchUsers(baseUrl)
        if (usersRes.isSuccess) {
            val loadedUsers = usersRes.getOrDefault(fallbackUsers())
            _backendUsers.value = loadedUsers
            val now = System.currentTimeMillis()
            loadedUsers.forEach { u ->
                val fps = u.footprints.ifEmpty { fallbackFootprintsFor(u) }
                userProfileCache[u.id] = now to UserPublicProfile(u, followerCount = 12, followingCount = 6, footprints = fps)
            }
            _backendConnected.value = true
        } else {
            _backendConnected.value = false
            return
        }

        val currentUsername = _userProfile.value.username.ifBlank { "bear" }
        val loginRes = WanderPopApiClient.login(baseUrl, currentUsername, "password123")
        if (loginRes.isSuccess) {
            val (token, user) = loginRes.getOrThrow()
            saveSession(token, user)
            refreshChatsFromBackend()
        } else if (authToken != null) {
            refreshChatsFromBackend()
        }
        refreshSpotsFromBackend()
    }

    suspend fun refreshSpotsFromBackend() {
        val baseUrl = _apiSettings.value.backendBaseUrl
        val res = WanderPopApiClient.fetchAllSpots(baseUrl).getOrNull() ?: return
        if (res.isEmpty()) return
        // 保留本地已点赞/已收藏状态
        val localStateMap = _plazaPins.value.associateBy { it.id }
        val merged = res.map { bucket ->
            bucket.copy(
                posts = bucket.posts.map { p ->
                    val old = localStateMap[p.id]
                    if (old != null) p.copy(isLiked = old.isLiked, isBookmarked = old.isBookmarked) else p
                }
            )
        }
        _spotBuckets.value = merged
        syncFlatPinsFromBuckets()
    }

    suspend fun loginBackendAccount(username: String, password: String): Result<BackendUser> {
        val baseUrl = _apiSettings.value.backendBaseUrl
        val res = WanderPopApiClient.login(baseUrl, username.trim(), password)
        return res.map { (token, user) ->
            _backendConnected.value = true
            saveSession(token, user)
            WanderPopApiClient.fetchUsers(baseUrl).onSuccess { _backendUsers.value = it }
            refreshChatsFromBackend()
            user
        }
    }

    suspend fun registerBackendAccount(username: String, password: String, nickname: String): Result<BackendUser> {
        val baseUrl = _apiSettings.value.backendBaseUrl
        val res = WanderPopApiClient.register(baseUrl, username.trim(), password, nickname.trim())
        return res.map { (token, user) ->
            _backendConnected.value = true
            saveSession(token, user)
            WanderPopApiClient.fetchUsers(baseUrl).onSuccess { _backendUsers.value = it }
            refreshChatsFromBackend()
            user
        }
    }

    private fun saveSession(token: String, user: BackendUser) {
        authToken = token
        prefs.edit().putString("auth_token", token).apply()
        val cur = _userProfile.value
        updateUserProfile(
            cur.copy(
                userId = user.id,
                username = user.username,
                nickname = user.nickname,
                bio = user.bio.ifBlank { cur.bio },
                homeCity = user.homeCity.ifBlank { cur.homeCity },
                avatarColorIndex = user.colorIndex,
                tasteTags = user.tasteTags.ifEmpty { cur.tasteTags }
            )
        )
    }

    suspend fun ensureBackendToken(): String? {
        authToken?.let { return it }
        syncWithBackend()
        return authToken
    }

    suspend fun streamAiChatViaBackend(
        prompt: String,
        tripId: String?,
        onThinking: suspend (String) -> Unit,
        onDelta: suspend (String) -> Unit,
        onPoiList: suspend (messageId: String, city: String, pois: List<AiSuggestedPoi>) -> Unit,
        onJourneyPlan: suspend (title: String, city: String, daysCount: Int, styleTag: String, stops: List<SampleStop>) -> Unit,
        onDone: suspend () -> Unit
    ): Result<Unit> {
        val token = ensureBackendToken() ?: return Result.failure(IllegalStateException("后端未就绪"))
        return WanderPopApiClient.streamBackendAiChat(
            baseUrl = _apiSettings.value.backendBaseUrl,
            token = token,
            prompt = prompt,
            tripId = tripId,
            onThinking = onThinking,
            onDelta = onDelta,
            onPoiList = onPoiList,
            onJourneyPlan = onJourneyPlan,
            onDone = onDone
        )
    }

    suspend fun parseTravelNoteViaBackend(rawText: String): WanderPopApiClient.ParsedTravelNoteResult? {
        val token = ensureBackendToken() ?: return null
        return WanderPopApiClient.parseTravelNoteBackend(_apiSettings.value.backendBaseUrl, token, rawText).getOrNull()
    }

    suspend fun enhancePostWithBackendAiScan(pinId: String) {
        val pin = _plazaPins.value.firstOrNull { it.id == pinId } ?: return
        val token = ensureBackendToken() ?: return
        // 若是刚发布的本地新帖，直接持久化写入后端 SQLite 数据库（自动执行 DeepSeek 扫描 + 45m Snap-to-Spot 空间归并）
        if (pinId.startsWith("pin_user_")) {
            val createdBucket = WanderPopApiClient.createSpotPostBackend(
                baseUrl = _apiSettings.value.backendBaseUrl,
                token = token,
                title = pin.tripTitle,
                bodyText = pin.highlightNote,
                images = pin.imageSources,
                styleTag = pin.styleTag,
                cityName = pin.cityName,
                districtName = pin.districtName.ifBlank { "大唐不夜城" },
                spotName = pin.shortTitle,
                lat = pin.lat,
                lng = pin.lng,
                cardBgHex = pin.cardBgHex,
                cardAccentHex = pin.cardAccentHex
            ).getOrNull()
            if (createdBucket != null) {
                refreshSpotsFromBackend()
                return
            }
        }
        val scanned = WanderPopApiClient.scanPostBackend(
            baseUrl = _apiSettings.value.backendBaseUrl,
            token = token,
            title = pin.tripTitle,
            bodyText = pin.highlightNote,
            fallbackLat = pin.lat,
            fallbackLng = pin.lng
        ).getOrNull() ?: return

        _spotBuckets.update { buckets ->
            buckets.map { b ->
                b.copy(
                    posts = b.posts.map { item ->
                        if (item.id == pinId) {
                            item.copy(
                                sampleStops = if (scanned.hasSpots) scanned.stops else emptyList(),
                                aiScanSummary = if (scanned.hasSpots) scanned.summary else null,
                                addressHint = if (scanned.hasSpots) scanned.stops.first().title else item.addressHint
                            )
                        } else item
                    }
                )
            }
        }
        syncFlatPinsFromBuckets()
    }

    suspend fun refreshChatsFromBackend() {
        val token = authToken ?: return
        val baseUrl = _apiSettings.value.backendBaseUrl
        WanderPopApiClient.fetchChats(baseUrl, token).onSuccess { rooms ->
            _backendConnected.value = true
            _chatRooms.value = rooms
        }
    }

    suspend fun loadChatMessages(roomId: String) {
        val token = authToken ?: return
        val baseUrl = _apiSettings.value.backendBaseUrl
        WanderPopApiClient.fetchMessages(baseUrl, token, roomId).onSuccess { msgs ->
            _chatMessages.update { it + (roomId to msgs) }
        }
    }

    suspend fun openOrCreateDirectChat(targetUser: BackendUser): ChatRoomUiModel {
        val token = authToken
        val baseUrl = _apiSettings.value.backendBaseUrl
        if (token != null && _backendConnected.value) {
            val remote = WanderPopApiClient.openDirectChat(baseUrl, token, targetUser.id).getOrNull()
            if (remote != null) {
                refreshChatsFromBackend()
                loadChatMessages(remote.id)
                return remote
            }
        }
        val existing = _chatRooms.value.firstOrNull { r ->
            r.roomType == "DIRECT" && r.members.any { it.id == targetUser.id }
        }
        if (existing != null) return existing
        val me = _userProfile.value
        val localRoom = ChatRoomUiModel(
            id = "cht_local_${UUID.randomUUID().toString().take(6)}",
            roomType = "DIRECT",
            name = targetUser.nickname,
            ownerId = me.userId,
            members = listOf(
                BackendUser(me.userId, me.username, me.nickname, "🐻", me.bio, me.homeCity, me.tasteTags, me.avatarColorIndex),
                targetUser
            ),
            lastMessage = "开始和 ${targetUser.nickname} 聊聊旅行计划吧",
            lastSenderName = "",
            lastTime = "刚刚"
        )
        _chatRooms.update { listOf(localRoom) + it }
        return localRoom
    }

    suspend fun createGroupChat(name: String, memberUsers: List<BackendUser>): ChatRoomUiModel {
        val cleanName = name.trim().ifBlank { "旅行搭子群" }
        val token = authToken
        val baseUrl = _apiSettings.value.backendBaseUrl
        if (token != null && _backendConnected.value) {
            val remote = WanderPopApiClient.createGroupChat(baseUrl, token, cleanName, memberUsers.map { it.id }).getOrNull()
            if (remote != null) {
                refreshChatsFromBackend()
                loadChatMessages(remote.id)
                return remote
            }
        }
        val me = _userProfile.value
        val meUser = BackendUser(me.userId, me.username, me.nickname, "🐻", me.bio, me.homeCity, me.tasteTags, me.avatarColorIndex)
        val roomId = "cht_grp_${UUID.randomUUID().toString().take(6)}"
        val room = ChatRoomUiModel(
            id = roomId,
            roomType = "GROUP",
            name = cleanName,
            ownerId = me.userId,
            members = (listOf(meUser) + memberUsers).distinctBy { it.id },
            lastMessage = "创建了群聊「$cleanName」",
            lastSenderName = me.nickname,
            lastTime = "刚刚"
        )
        _chatRooms.update { listOf(room) + it }
        _chatMessages.update {
            it + (roomId to listOf(
                ChatMessageUiModel("m_${UUID.randomUUID().toString().take(6)}", roomId, me.userId, me.nickname, "TEXT", "我创建了群聊「$cleanName」，欢迎各位搭子！", "刚刚")
            ))
        }
        return room
    }

    suspend fun addMembersToGroup(roomId: String, newUsers: List<BackendUser>) {
        if (newUsers.isEmpty()) return
        val token = authToken
        val baseUrl = _apiSettings.value.backendBaseUrl
        if (token != null && _backendConnected.value) {
            WanderPopApiClient.addGroupMembers(baseUrl, token, roomId, newUsers.map { it.id }).onSuccess {
                refreshChatsFromBackend()
                loadChatMessages(roomId)
                return
            }
        }
        _chatRooms.update { list ->
            list.map { r ->
                if (r.id == roomId) r.copy(members = (r.members + newUsers).distinctBy { it.id }) else r
            }
        }
    }

    suspend fun renameGroupChat(roomId: String, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        val token = authToken
        val baseUrl = _apiSettings.value.backendBaseUrl
        if (token != null && _backendConnected.value) {
            WanderPopApiClient.renameGroup(baseUrl, token, roomId, clean).onSuccess {
                refreshChatsFromBackend()
                return
            }
        }
        _chatRooms.update { list -> list.map { if (it.id == roomId) it.copy(name = clean) else it } }
    }

    suspend fun sendChatMessage(roomId: String, content: String, msgType: String = "TEXT") {
        val text = content.trim()
        if (text.isEmpty()) return
        val token = authToken
        val baseUrl = _apiSettings.value.backendBaseUrl
        if (token != null && _backendConnected.value) {
            val remote = WanderPopApiClient.sendMessage(baseUrl, token, roomId, text, msgType).getOrNull()
            if (remote != null) {
                _chatMessages.update { map ->
                    val old = map[roomId].orEmpty()
                    map + (roomId to (old + remote))
                }
                refreshChatsFromBackend()
                return
            }
        }
        val me = _userProfile.value
        val msg = ChatMessageUiModel(
            id = "m_${UUID.randomUUID().toString().take(8)}",
            roomId = roomId,
            senderId = me.userId,
            senderName = me.nickname,
            msgType = msgType,
            content = text,
            timeText = "刚刚"
        )
        _chatMessages.update { map ->
            val old = map[roomId].orEmpty()
            map + (roomId to (old + msg))
        }
        _chatRooms.update { list ->
            val target = list.firstOrNull { it.id == roomId } ?: return@update list
            val updated = target.copy(lastMessage = text, lastSenderName = me.nickname, lastTime = "刚刚")
            listOf(updated) + list.filterNot { it.id == roomId }
        }
    }

    fun toggleTasteTag(tag: String) {
        val cur = _userProfile.value
        val next = if (tag in cur.tasteTags) cur.tasteTags - tag else cur.tasteTags + tag
        updateUserProfile(cur.copy(tasteTags = next))
    }

    fun toggleFollowAuthor(authorName: String) {
        _followedAuthors.update { set ->
            if (authorName in set) set - authorName else set + authorName
        }
    }

    private fun loadApiSettings(): ApiSettings = ApiSettings(
        llmBaseUrl = prefs.getString("llm_base_url", "") ?: "",
        llmApiKey = prefs.getString("llm_api_key", "") ?: "",
        llmModel = prefs.getString("llm_model", "deepseek-chat") ?: "deepseek-chat",
        amapKey = prefs.getString("amap_key", "") ?: "",
        backendBaseUrl = prefs.getString("backend_base_url", "http://127.0.0.1:8000") ?: "http://127.0.0.1:8000"
    )

    fun updateApiSettings(settings: ApiSettings) {
        _apiSettings.value = settings
        prefs.edit()
            .putString("llm_base_url", settings.llmBaseUrl)
            .putString("llm_api_key", settings.llmApiKey)
            .putString("llm_model", settings.llmModel)
            .putString("amap_key", settings.amapKey)
            .putString("backend_base_url", settings.backendBaseUrl)
            .apply()
    }

    // ---------- 足迹交互 ----------
    fun addOrIncrementFootprint(cityName: String, lat: Double, lng: Double) {
        val clean = cityName.trim()
        if (clean.isEmpty()) return
        _footprints.update { list ->
            val existing = list.firstOrNull { it.cityName == clean }
            if (existing != null) {
                list.map { if (it.cityName == clean) it.copy(visitCount = it.visitCount + 1) else it }
            } else {
                listOf(FootprintCity(clean, "📍", lat, lng, 1, listOf("桃子" to "🍑"))) + list
            }
        }
    }

    fun removeFootprint(cityName: String) {
        _footprints.update { it.filterNot { f -> f.cityName == cityName } }
    }

    // ---------- 探索广场帖子交互（同步更新地点桶 + 异步写入后端数据库） ----------
    fun togglePlazaLike(pinId: String) {
        _spotBuckets.update { buckets ->
            buckets.map { b ->
                b.copy(
                    posts = b.posts.map { pin ->
                        if (pin.id == pinId) {
                            val liked = !pin.isLiked
                            pin.copy(isLiked = liked, likeCount = (pin.likeCount + if (liked) 1 else -1).coerceAtLeast(0))
                        } else pin
                    }
                )
            }
        }
        syncFlatPinsFromBuckets()
    }

    suspend fun syncPlazaLikeToBackend(pinId: String) {
        val token = authToken ?: return
        if (_backendConnected.value) {
            WanderPopApiClient.likePostBackend(_apiSettings.value.backendBaseUrl, token, pinId)
        }
    }

    fun togglePlazaBookmark(pinId: String) {
        _spotBuckets.update { buckets ->
            buckets.map { b ->
                b.copy(
                    posts = b.posts.map { pin ->
                        if (pin.id == pinId) {
                            val next = !pin.isBookmarked
                            pin.copy(isBookmarked = next, bookmarkCount = (pin.bookmarkCount + if (next) 1 else -1).coerceAtLeast(0))
                        } else pin
                    }
                )
            }
        }
        syncFlatPinsFromBuckets()
    }

    suspend fun syncPlazaBookmarkToBackend(pinId: String) {
        val token = authToken ?: return
        if (_backendConnected.value) {
            WanderPopApiClient.bookmarkPostBackend(_apiSettings.value.backendBaseUrl, token, pinId)
        }
    }

    fun addPlazaComment(pinId: String, content: String) {
        val text = content.trim()
        if (text.isEmpty()) return
        val author = _userProfile.value.nickname
        val newCmt = PostComment(UUID.randomUUID().toString().take(8), author, text, "刚刚")
        _spotBuckets.update { buckets ->
            buckets.map { b ->
                b.copy(
                    posts = b.posts.map { pin ->
                        if (pin.id == pinId) pin.copy(comments = listOf(newCmt) + pin.comments) else pin
                    }
                )
            }
        }
        syncFlatPinsFromBuckets()
    }

    suspend fun syncPlazaCommentToBackend(pinId: String, content: String) {
        val token = authToken ?: return
        if (_backendConnected.value) {
            WanderPopApiClient.commentPostBackend(_apiSettings.value.backendBaseUrl, token, pinId, content)
        }
    }

    /**
     * 发帖（小红书/朋友圈形态）：支持 1~9 张真实图片 + 纯文字正文；
     * 1. 自动执行 AI 文本扫描：若包含具体地点/店铺则生成「打卡推荐」卡片；
     * 2. 自动执行 45m Snap-to-Spot 空间归并：若距离已有地点 <= 45 米或同名，自动并入该地点桶（实现同地多帖层叠聚合）！
     */
    fun publishPlazaPost(
        title: String,
        bodyText: String,
        imageSources: List<String>,
        styleTag: String,
        cardThemeIdx: Int,
        customLat: Double? = null,
        customLng: Double? = null,
        targetSpotId: String? = null
    ): PlazaMapPin {
        val themes = listOf(
            0xFFFFECEA to 0xFFE04843, // 朱砂绯
            0xFFFFF6E6 to 0xFFD9821E, // 暖杏金
            0xFFE6F8F1 to 0xFF1A966E, // 青瓷绿
            0xFFF2EEFF to 0xFF6B5CE7, // 黛紫雅
            0xFFE8F4FF to 0xFF2878DA, // 晴空蓝
            0xFFFEEEF5 to 0xFFD64584  // 樱花粉
        )
        val (bgHex, accentHex) = themes[cardThemeIdx.coerceIn(0, themes.lastIndex)]
        val me = _userProfile.value.nickname
        val existingTarget = targetSpotId?.let { tid -> _spotBuckets.value.firstOrNull { it.id == tid } }
        val baseLat = existingTarget?.lat ?: customLat ?: (34.2145 + ((-38..38).random() / 10000.0))
        val baseLng = existingTarget?.lng ?: customLng ?: (108.9650 + ((-45..45).random() / 10000.0))

        val scannedStops = aiScanPostForSpots(title, bodyText, baseLat, baseLng)
        val cleanTitle = title.trim().ifBlank {
            scannedStops.firstOrNull()?.title ?: bodyText.trim().take(12).ifBlank { "街区随手拍" }
        }
        val finalImages = imageSources.take(9).ifEmpty { listOf("res:spot_datang") }
        val finalLat = existingTarget?.lat ?: scannedStops.firstOrNull()?.lat ?: baseLat
        val finalLng = existingTarget?.lng ?: scannedStops.firstOrNull()?.lng ?: baseLng

        // Snap-to-Spot 45 米空间归并：检查是否落在已有地点桶附近
        val matchedBucket = existingTarget ?: _spotBuckets.value.firstOrNull { b ->
            haversineMeters(finalLat, finalLng, b.lat, b.lng) <= 45 ||
                (scannedStops.isNotEmpty() && (b.shortName.contains(scannedStops.first().title) || scannedStops.first().title.contains(b.shortName)))
        }

        val resolvedSpotId = matchedBucket?.id ?: "spt_user_${UUID.randomUUID().toString().take(6)}"
        val resolvedCity = matchedBucket?.cityName ?: "西安"
        val resolvedDistrict = matchedBucket?.districtName ?: "大唐不夜城"
        val resolvedShortName = matchedBucket?.shortName ?: cleanTitle.take(8)

        val pin = PlazaMapPin(
            id = "pin_user_${UUID.randomUUID().toString().take(6)}",
            spotId = resolvedSpotId,
            tripTitle = cleanTitle,
            shortTitle = resolvedShortName,
            cityName = resolvedCity,
            districtName = resolvedDistrict,
            spotCategory = styleTag,
            addressHint = matchedBucket?.addressHint ?: if (scannedStops.isNotEmpty()) scannedStops.first().title else "大唐不夜城附近",
            cardBgHex = matchedBucket?.cardBgHex ?: bgHex,
            cardAccentHex = matchedBucket?.cardAccentHex ?: accentHex,
            coverDrawableName = finalImages.first().removePrefix("res:"),
            imageSources = finalImages,
            landmarkEmoji = "🏮",
            lat = matchedBucket?.lat ?: finalLat,
            lng = matchedBucket?.lng ?: finalLng,
            authorName = me,
            authorEmoji = "🐻",
            teammateEmojis = listOf("🐻"),
            styleTag = styleTag,
            daysCount = 1,
            highlightNote = bodyText.trim().ifBlank { cleanTitle },
            aiScanSummary = if (scannedStops.isNotEmpty()) "AI 已从正文中识别出 ${scannedStops.size} 处打卡推荐" else null,
            likeCount = 1,
            bookmarkCount = 0,
            forkCount = 0,
            isLiked = true,
            comments = emptyList(),
            sampleStops = scannedStops
        )

        if (matchedBucket != null) {
            _spotBuckets.update { list ->
                list.map { b ->
                    if (b.id == matchedBucket.id) b.copy(posts = listOf(pin) + b.posts, heatScore = b.heatScore + 1.2) else b
                }
            }
        } else {
            val newBucket = SpotBucket(
                id = resolvedSpotId,
                cityName = resolvedCity,
                districtName = resolvedDistrict,
                name = cleanTitle,
                shortName = resolvedShortName,
                category = styleTag,
                addressHint = pin.addressHint,
                lat = finalLat,
                lng = finalLng,
                cardBgHex = bgHex,
                cardAccentHex = accentHex,
                coverKey = finalImages.first(),
                heatScore = 18.0,
                posts = listOf(pin)
            )
            _spotBuckets.update { listOf(newBucket) + it }
        }
        syncFlatPinsFromBuckets()
        return pin
    }

    /**
     * AI 帖子内容扫描器：自动识别正文中的具体地标、宝藏小店、美食与推荐时段。
     * 若未提及具体位置/店铺，返回空列表（帖子详情仅展示用户原生图文）。
     */
    fun aiScanPostForSpots(title: String, body: String, fallbackLat: Double, fallbackLng: Double): List<SampleStop> {
        val full = "$title $body"
        val timeMatch = Regex("(\\d{1,2}[:：]\\d{2}|[早午傍晚]上?\\s*\\d{1,2}\\s*点)").find(full)?.value
        val defaultTime = timeMatch?.replace("：", ":")?.let {
            if (it.contains(":")) it else "18:30"
        } ?: "16:30"

        val knownVenues = listOf(
            Triple("大雁塔", EventType.PLAY, 34.2224 to 108.9642),
            Triple("大唐不夜城", EventType.WALKING, 34.2122 to 108.9642),
            Triple("盛唐密盒", EventType.PLAY, 34.2108 to 108.9644),
            Triple("长安十二时辰", EventType.PLAY, 34.2156 to 108.9698),
            Triple("曲江书城", EventType.WALKING, 34.2082 to 108.9696),
            Triple("大唐芙蓉园", EventType.PLAY, 34.2128 to 108.9762),
            Triple("紫云楼", EventType.PLAY, 34.2128 to 108.9762),
            Triple("大悦城", EventType.PLAY, 34.2176 to 108.9588),
            Triple("翠华路", EventType.RESTAURANT, 34.2116 to 108.9574),
            Triple("肉夹馍", EventType.RESTAURANT, 34.2116 to 108.9574),
            Triple("慈恩寺", EventType.PLAY, 34.2198 to 108.9642),
            Triple("钟楼", EventType.PLAY, 34.2610 to 108.9470),
            Triple("回民街", EventType.RESTAURANT, 34.2650 to 108.9410)
        )

        val result = mutableListOf<SampleStop>()
        val seen = mutableSetOf<String>()
        knownVenues.forEach { (kw, type, coord) ->
            if (full.contains(kw) && seen.add(kw)) {
                result.add(
                    SampleStop(
                        dayIndex = 1,
                        title = kw,
                        eventType = type,
                        lat = coord.first,
                        lng = coord.second,
                        startTime = defaultTime,
                        note = "AI 识别自正文提及的打卡点"
                    )
                )
            }
        }

        // 通用中文店铺/街区实体正则提取（如「某某咖啡馆」「某某书店」「某某小巷」「某某餐厅」）
        val entityRegex = Regex("([\\u4e00-\\u9fa5A-Za-z0-9]{2,8}(?:咖啡馆|咖啡店|咖啡|茶馆|茶社|书店|小店|餐馆|餐厅|火锅|面馆|夜市|天台|广场|公园|博物馆|美术馆|步行街|小巷|胡同))")
        entityRegex.findAll(full).forEach { m ->
            val name = m.groupValues[1]
            if (seen.none { name.contains(it) || it.contains(name) } && result.size < 4) {
                seen.add(name)
                val type = if (name.endsWith("咖啡") || name.endsWith("咖啡馆") || name.endsWith("咖啡店") || name.endsWith("茶馆") || name.endsWith("餐厅") || name.endsWith("火锅") || name.endsWith("面馆")) {
                    EventType.RESTAURANT
                } else EventType.PLAY
                result.add(
                    SampleStop(
                        dayIndex = 1,
                        title = name,
                        eventType = type,
                        lat = fallbackLat,
                        lng = fallbackLng,
                        startTime = defaultTime,
                        note = "AI 从正文自动提取的地点"
                    )
                )
            }
        }

        return result.take(4)
    }

    // ---------- Trips & Room Flows ----------
    val tripsFlow: Flow<List<TripUiModel>> = dao.observeTrips().map { list -> list.map { it.toUi() } }

    val aiAddedPlaceIdsFlow: Flow<Set<String>> = dao.observeAiAddedPlaces().map { list ->
        list.map { "${it.messageUuid}:${it.placeId}" }.toSet()
    }

    fun observeTrip(tripId: String): Flow<TripUiModel?> = dao.observeTrip(tripId).map { it?.toUi() }

    fun observeEvents(tripId: String): Flow<List<TripEventUiModel>> = dao.observeEvents(tripId).map { list ->
        list.map {
            TripEventUiModel(
                id = it.id,
                tripId = it.tripId,
                dayIndex = it.dayIndex,
                orderIndex = it.orderIndex,
                eventType = EventType.fromName(it.eventType),
                poiId = it.poiId,
                title = it.title,
                address = it.address,
                lat = it.lat,
                lng = it.lng,
                startTime = it.startTime,
                durationMin = it.durationMin,
                note = it.note,
                proposedBy = it.proposedBy
            )
        }
    }

    fun observeCandidates(tripId: String): Flow<List<CandidatePoiUiModel>> =
        dao.observeCandidates(tripId).map { list ->
            list.map {
                CandidatePoiUiModel(
                    id = it.id,
                    tripId = it.tripId,
                    poiId = it.poiId,
                    name = it.name,
                    eventType = EventType.fromName(it.eventType),
                    lat = it.lat,
                    lng = it.lng,
                    proposedBy = it.proposedBy,
                    proposedEmoji = it.proposedEmoji,
                    reason = it.reason,
                    upVotes = it.upVotes,
                    maybeVotes = it.maybeVotes,
                    downVotes = it.downVotes,
                    myVote = it.myVote?.let { v -> runCatching { VoteType.valueOf(v) }.getOrNull() },
                    scheduledDay = it.scheduledDay
                )
            }
        }

    fun observeComments(tripId: String): Flow<List<TripCommentUiModel>> =
        dao.observeComments(tripId).map { list ->
            list.map {
                TripCommentUiModel(it.id, it.tripId, it.targetEventId, it.authorName, it.authorEmoji, it.content, it.timeText)
            }
        }

    fun observeChecklist(tripId: String): Flow<List<ChecklistItemUiModel>> =
        dao.observeChecklist(tripId).map { list ->
            list.map {
                ChecklistItemUiModel(it.id, it.tripId, it.category, it.title, it.assigneeName, it.assigneeEmoji, it.isChecked)
            }
        }

    fun observeExpenses(tripId: String): Flow<List<TripExpenseUiModel>> =
        dao.observeExpenses(tripId).map { list ->
            list.map {
                TripExpenseUiModel(
                    id = it.id,
                    tripId = it.tripId,
                    title = it.title,
                    category = it.category,
                    amount = it.amount,
                    currency = it.currency,
                    amountCny = it.amountCny,
                    payerName = it.payerName,
                    participants = it.participantsCsv.split("|").filter { p -> p.isNotBlank() }
                )
            }
        }

    suspend fun ensureSeeded() {
        if (dao.countTrips() > 0) return
        val daliTripId = "trip_dali_demo"
        dao.upsertTrip(
            TripEntity(
                id = daliTripId,
                title = "云南大理·躺平看云 3 日游",
                cityName = "大理",
                coverEmoji = "⛵",
                daysCount = 3,
                styleTag = "躺平治愈",
                inviteCode = "DALI88",
                isPublic = true,
                forkedFromAuthor = null,
                likeCount = 128,
                isLiked = true,
                forkCount = 46,
                membersJson = encodeMembers(defaultMembers()),
                createdAt = System.currentTimeMillis()
            )
        )
        dao.upsertEvents(
            listOf(
                TripEventEntity("ev_1", daliTripId, 1, 0, EventType.TRAIN.name, "poi_dali_station", "大理站抵达", "大理市巍山路", 25.5892, 100.2498, "10:30", 30, "出站直接打车去民宿放行李", "我"),
                TripEventEntity("ev_2", daliTripId, 1, 1, EventType.CUSTOM_HOTEL.name, "poi_dali_inn", "洱海生态廊道海景民宿", "才村码头附近", 25.7145, 100.1932, "11:30", 60, "阳台上就能看到苍山和海鸥！", "桃子"),
                TripEventEntity("ev_3", daliTripId, 1, 2, EventType.RESTAURANT.name, "poi_dali_food", "菌子野生菌火锅", "古城人民路", 25.6941, 100.1635, "13:00", 90, "记得提前线上取号，见手青超鲜", "阿宇"),
                TripEventEntity("ev_4", daliTripId, 1, 3, EventType.BICYCLE.name, "poi_dali_s_bay", "磻溪村 S 弯骑行追日落", "洱海西岸生态廊道", 25.7640, 100.1725, "16:00", 120, "租一辆薄荷绿小电驴拍电影感照片", "桃子"),
                TripEventEntity("ev_5", daliTripId, 2, 0, EventType.PLAY.name, "poi_xizhou", "喜洲古镇 · 稻田咖啡", "喜洲镇四方街", 25.8535, 100.1301, "09:30", 150, "一定要吃刚出炉的破酥粑粑", "我"),
                TripEventEntity("ev_6", daliTripId, 2, 1, EventType.PLAY.name, "poi_shuanglang", "双廊古镇太阳宫下午茶", "洱海东北岸", 25.9102, 100.1945, "14:30", 120, "坐船看苍山十九峰倒影", "阿宇"),
                TripEventEntity("ev_7", daliTripId, 3, 0, EventType.WALKING.name, "poi_ancient_town", "大理古城床单厂艺术区", "古城苍坪街", 25.6910, 100.1602, "10:00", 120, "逛独立手账铺、买手绘明信片", "桃子")
            )
        )
        dao.upsertCandidates(
            listOf(
                CandidatePoiEntity("cand_1", daliTripId, "poi_shaxi", "沙溪古镇 · 先锋书局", EventType.PLAY.name, 26.3182, 99.8490, "桃子", "🍑", "茶马古道保存最完整的古镇，像宫崎骏动画！", 3, 0, 0, VoteType.UP.name, null),
                CandidatePoiEntity("cand_2", daliTripId, "poi_ideal", "理想邦圣托里尼", EventType.LOCATION_OTHER.name, 25.6898, 100.2785, "阿宇", "🦊", "海东拍蓝白大片很出片，但离古城有点远", 1, 1, 1, null, null),
                CandidatePoiEntity("cand_3", daliTripId, "poi_coffee", "心邸咖啡 · 日出机位", EventType.RESTAURANT.name, 25.7192, 100.1910, "丸子", "🍡", "就在才村旁边，早上 7 点看丁达尔效应绝了", 2, 1, 0, VoteType.UP.name, null)
            )
        )
        dao.upsertComments(
            listOf(
                TripCommentEntity("cmt_1", daliTripId, "ev_4", "桃子", "🍑", "S 弯下午 5 点光线最温柔，我已经带了拍立得相纸！", "10 分钟前", System.currentTimeMillis() - 600_000),
                TripCommentEntity("cmt_2", daliTripId, null, "阿宇", "🦊", "大家投票看看要不要把沙溪塞进 Day 3？我负责联系包车～", "28 分钟前", System.currentTimeMillis() - 1_680_000)
            )
        )
        dao.upsertChecklist(
            listOf(
                ChecklistItemEntity("chk_1", daliTripId, "证件与交通", "身份证 & 学生证", "我", "🐻", true),
                ChecklistItemEntity("chk_2", daliTripId, "电子装备", "拍立得 + 3 盒相纸", "桃子", "🍑", true),
                ChecklistItemEntity("chk_3", daliTripId, "电子装备", "20000mAh 共享充电宝 + 排插", "阿宇", "🦊", false),
                ChecklistItemEntity("chk_4", daliTripId, "防晒与衣物", "高倍防晒霜 & 墨镜（高原紫外线强）", "丸子", "🍡", false),
                ChecklistItemEntity("chk_5", daliTripId, "药品应急", "肠胃药 + 晕车贴", "我", "🐻", false)
            )
        )
        dao.upsertExpenses(
            listOf(
                TripExpenseEntity("exp_1", daliTripId, "洱海海景民宿 2 晚", "住宿", 1200.0, "CNY", 1200.0, "阿宇", "我|桃子|阿宇|丸子", System.currentTimeMillis() - 3600_000),
                TripExpenseEntity("exp_2", daliTripId, "野生菌火锅聚餐", "餐饮", 460.0, "CNY", 460.0, "桃子", "我|桃子|阿宇|丸子", System.currentTimeMillis() - 1800_000)
            )
        )
    }

    suspend fun forkPlazaTrip(pin: PlazaMapPin): String {
        val newId = "trip_fork_${UUID.randomUUID().toString().take(8)}"
        val code = (pin.cityName.hashCode().toUInt().toString(36).uppercase() + (10..99).random()).take(6)
        dao.upsertTrip(
            TripEntity(
                id = newId,
                title = "${pin.tripTitle} (抄作业版)",
                cityName = pin.cityName,
                coverEmoji = pin.landmarkEmoji,
                daysCount = pin.daysCount,
                styleTag = pin.styleTag,
                inviteCode = code,
                isPublic = false,
                forkedFromAuthor = pin.authorName,
                likeCount = 0,
                isLiked = false,
                forkCount = 0,
                membersJson = encodeMembers(defaultMembers().take(2)),
                createdAt = System.currentTimeMillis()
            )
        )
        val events = pin.sampleStops.mapIndexed { idx, stop ->
            TripEventEntity(
                id = "ev_${UUID.randomUUID().toString().take(8)}",
                tripId = newId,
                dayIndex = stop.dayIndex,
                orderIndex = idx,
                eventType = stop.eventType.name,
                poiId = "poi_${pin.id}_$idx",
                title = stop.title,
                address = "${pin.cityName}热门打卡点",
                lat = stop.lat,
                lng = stop.lng,
                startTime = stop.startTime,
                durationMin = 90,
                note = stop.note,
                proposedBy = "抄自 @${pin.authorName}"
            )
        }
        dao.upsertEvents(events)
        dao.upsertChecklist(
            listOf(
                ChecklistItemEntity("chk_${UUID.randomUUID().toString().take(6)}", newId, "必备证件", "身份证 / 护照", "我", "🐻", false),
                ChecklistItemEntity("chk_${UUID.randomUUID().toString().take(6)}", newId, "电子装备", "充电宝 + 相机", "桃子", "🍑", false)
            )
        )
        _plazaPins.update { list ->
            list.map { if (it.id == pin.id) it.copy(forkCount = it.forkCount + 1) else it }
        }
        return newId
    }

    suspend fun createEmptyTrip(title: String, cityName: String, days: Int, styleTag: String): String {
        val id = "trip_${UUID.randomUUID().toString().take(8)}"
        val code = UUID.randomUUID().toString().replace("-", "").take(6).uppercase()
        dao.upsertTrip(
            TripEntity(
                id = id,
                title = title.ifBlank { "${cityName}奇妙之旅" },
                cityName = cityName.ifBlank { "大理" },
                coverEmoji = "🎈",
                daysCount = days.coerceIn(1, 14),
                styleTag = styleTag,
                inviteCode = code,
                isPublic = false,
                forkedFromAuthor = null,
                likeCount = 0,
                isLiked = false,
                forkCount = 0,
                membersJson = encodeMembers(defaultMembers().take(2)),
                createdAt = System.currentTimeMillis()
            )
        )
        return id
    }

    suspend fun deleteTrip(tripId: String) {
        dao.deleteEventsByTrip(tripId)
        dao.deleteTrip(tripId)
    }

    suspend fun renameTrip(tripId: String, newTitle: String) {
        if (newTitle.isNotBlank()) dao.updateTitle(tripId, newTitle.trim())
    }

    suspend fun addDayToTrip(tripId: String) {
        val trip = dao.getTripById(tripId) ?: return
        if (trip.daysCount < 14) dao.updateDaysCount(tripId, trip.daysCount + 1)
    }

    suspend fun addTeammateToTrip(tripId: String, nickname: String) {
        val trip = dao.getTripById(tripId) ?: return
        val cur = decodeMembers(trip.membersJson).toMutableList()
        if (cur.any { it.name == nickname.trim() }) return
        cur.add(TripMember("u_${UUID.randomUUID().toString().take(5)}", nickname.trim(), "🙂", 0xFFD9E9FA, "EDITOR", true, 1))
        dao.updateMembers(tripId, encodeMembers(cur))
    }

    suspend fun createTripFromPlan(
        title: String,
        city: String,
        daysCount: Int,
        styleTag: String,
        stops: List<SampleStop>,
        sourceLabel: String = "AI 搭子"
    ): String {
        val id = createEmptyTrip(title, city, daysCount, styleTag)
        val entities = stops.mapIndexed { idx, s ->
            TripEventEntity(
                id = "ev_${UUID.randomUUID().toString().take(8)}",
                tripId = id,
                dayIndex = s.dayIndex,
                orderIndex = idx,
                eventType = s.eventType.name,
                poiId = "poi_ai_${idx}_${s.title.hashCode()}",
                title = s.title,
                address = city,
                lat = s.lat,
                lng = s.lng,
                startTime = s.startTime,
                durationMin = 90,
                note = s.note,
                proposedBy = sourceLabel
            )
        }
        dao.upsertEvents(entities)
        return id
    }

    suspend fun joinTripByInviteCode(code: String): String {
        val clean = code.trim().uppercase()
        val id = "trip_join_${UUID.randomUUID().toString().take(6)}"
        dao.upsertTrip(
            TripEntity(
                id = id,
                title = "好友邀请行程房 #$clean",
                cityName = "京都",
                coverEmoji = "⛩️",
                daysCount = 3,
                styleTag = "搭子热议",
                inviteCode = clean.ifBlank { "POP666" },
                isPublic = false,
                forkedFromAuthor = null,
                likeCount = 12,
                isLiked = false,
                forkCount = 2,
                membersJson = encodeMembers(defaultMembers()),
                createdAt = System.currentTimeMillis()
            )
        )
        dao.upsertEvents(
            listOf(
                TripEventEntity("ev_j1_$id", id, 1, 0, EventType.PLAY.name, "poi_kiyomizu", "清水寺清晨散步", "京都市东山区", 34.9949, 135.7850, "08:30", 120, "早起避开人潮拍二三年坂", "桃子"),
                TripEventEntity("ev_j2_$id", id, 1, 1, EventType.RESTAURANT.name, "poi_matcha", "宇治抹茶芭菲老店", "祇园花见小路", 35.0037, 135.7756, "12:00", 60, "招牌浓抹茶冰激凌必点", "阿宇")
            )
        )
        return id
    }

    suspend fun togglePublic(tripId: String, current: Boolean) {
        dao.updatePublic(tripId, !current)
    }

    suspend fun addEvent(
        tripId: String,
        dayIndex: Int,
        title: String,
        eventType: EventType,
        startTime: String,
        note: String,
        lat: Double,
        lng: Double,
        poiId: String = "poi_${UUID.randomUUID().toString().take(6)}",
        proposedBy: String = _userProfile.value.nickname
    ) {
        val existing = dao.getEventsForDay(tripId, dayIndex)
        dao.upsertEvent(
            TripEventEntity(
                id = "ev_${UUID.randomUUID().toString().take(8)}",
                tripId = tripId,
                dayIndex = dayIndex,
                orderIndex = existing.size,
                eventType = eventType.name,
                poiId = poiId,
                title = title,
                address = "地图选点",
                lat = lat,
                lng = lng,
                startTime = startTime,
                durationMin = 90,
                note = note,
                proposedBy = proposedBy
            )
        )
    }

    suspend fun updateEvent(
        event: TripEventUiModel,
        newTitle: String,
        newType: EventType,
        newDay: Int,
        newTime: String,
        newNote: String
    ) {
        val newOrder = if (newDay != event.dayIndex) dao.getEventsForDay(event.tripId, newDay).size else event.orderIndex
        dao.upsertEvent(
            TripEventEntity(
                id = event.id,
                tripId = event.tripId,
                dayIndex = newDay,
                orderIndex = newOrder,
                eventType = newType.name,
                poiId = event.poiId,
                title = newTitle.trim().ifBlank { event.title },
                address = event.address,
                lat = event.lat,
                lng = event.lng,
                startTime = newTime.trim().ifBlank { event.startTime },
                durationMin = event.durationMin,
                note = newNote.trim(),
                proposedBy = event.proposedBy
            )
        )
    }

    suspend fun deleteEvent(eventId: String) {
        dao.deleteEvent(eventId)
    }

    suspend fun moveEventUpOrDown(tripId: String, dayIndex: Int, eventId: String, moveUp: Boolean) {
        val list = dao.getEventsForDay(tripId, dayIndex).toMutableList()
        val idx = list.indexOfFirst { it.id == eventId }
        if (idx < 0) return
        val target = if (moveUp) idx - 1 else idx + 1
        if (target !in list.indices) return
        val item = list.removeAt(idx)
        list.add(target, item)
        dao.upsertEvents(list.mapIndexed { i, e -> e.copy(orderIndex = i) })
    }

    suspend fun proposeCandidate(tripId: String, name: String, eventType: EventType, reason: String) {
        dao.upsertCandidate(
            CandidatePoiEntity(
                id = "cand_${UUID.randomUUID().toString().take(8)}",
                tripId = tripId,
                poiId = "poi_cand_${UUID.randomUUID().toString().take(6)}",
                name = name,
                eventType = eventType.name,
                lat = 25.70 + ((-50..50).random() / 1000.0),
                lng = 100.18 + ((-50..50).random() / 1000.0),
                proposedBy = _userProfile.value.nickname,
                proposedEmoji = "🐻",
                reason = reason.ifBlank { "感觉超好玩，大家投票决定！" },
                upVotes = 1,
                maybeVotes = 0,
                downVotes = 0,
                myVote = VoteType.UP.name,
                scheduledDay = null
            )
        )
    }

    suspend fun voteCandidate(candidate: CandidatePoiUiModel, newVote: VoteType) {
        if (candidate.myVote == newVote) return
        var up = candidate.upVotes
        var maybe = candidate.maybeVotes
        var down = candidate.downVotes
        when (candidate.myVote) {
            VoteType.UP -> up = (up - 1).coerceAtLeast(0)
            VoteType.MAYBE -> maybe = (maybe - 1).coerceAtLeast(0)
            VoteType.DOWN -> down = (down - 1).coerceAtLeast(0)
            null -> Unit
        }
        when (newVote) {
            VoteType.UP -> up++
            VoteType.MAYBE -> maybe++
            VoteType.DOWN -> down++
        }
        dao.upsertCandidate(
            CandidatePoiEntity(
                id = candidate.id,
                tripId = candidate.tripId,
                poiId = candidate.poiId,
                name = candidate.name,
                eventType = candidate.eventType.name,
                lat = candidate.lat,
                lng = candidate.lng,
                proposedBy = candidate.proposedBy,
                proposedEmoji = candidate.proposedEmoji,
                reason = candidate.reason,
                upVotes = up,
                maybeVotes = maybe,
                downVotes = down,
                myVote = newVote.name,
                scheduledDay = candidate.scheduledDay
            )
        )
    }

    suspend fun promoteCandidateToDay(candidate: CandidatePoiUiModel, dayIndex: Int) {
        addEvent(
            tripId = candidate.tripId,
            dayIndex = dayIndex,
            title = candidate.name,
            eventType = candidate.eventType,
            startTime = "15:00",
            note = "高票入选：${candidate.reason}",
            lat = candidate.lat,
            lng = candidate.lng,
            poiId = candidate.poiId,
            proposedBy = candidate.proposedBy
        )
        dao.upsertCandidate(
            CandidatePoiEntity(
                id = candidate.id,
                tripId = candidate.tripId,
                poiId = candidate.poiId,
                name = candidate.name,
                eventType = candidate.eventType.name,
                lat = candidate.lat,
                lng = candidate.lng,
                proposedBy = candidate.proposedBy,
                proposedEmoji = candidate.proposedEmoji,
                reason = candidate.reason,
                upVotes = candidate.upVotes,
                maybeVotes = candidate.maybeVotes,
                downVotes = candidate.downVotes,
                myVote = candidate.myVote?.name,
                scheduledDay = dayIndex
            )
        )
    }

    suspend fun addComment(tripId: String, targetEventId: String?, content: String) {
        dao.upsertComment(
            TripCommentEntity(
                id = "cmt_${UUID.randomUUID().toString().take(8)}",
                tripId = tripId,
                targetEventId = targetEventId,
                authorName = _userProfile.value.nickname,
                authorEmoji = "🐻",
                content = content,
                timeText = "刚刚",
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun toggleChecklist(item: ChecklistItemUiModel) {
        dao.upsertChecklistItem(
            ChecklistItemEntity(item.id, item.tripId, item.category, item.title, item.assigneeName, item.assigneeEmoji, !item.isChecked)
        )
    }

    suspend fun deleteChecklistItem(itemId: String) {
        dao.deleteChecklistItem(itemId)
    }

    suspend fun importChecklistTemplate(tripId: String, templateKey: String, assignee: TripMember) {
        val entries = when (templateKey) {
            "海岛防晒" -> listOf("防晒装备" to "SPF50+ 防水防晒霜 + 墨镜", "玩水装备" to "泳衣 + 手机防水袋", "电子装备" to "运动相机")
            "高原保暖" -> listOf("保暖衣物" to "防风冲锋衣 + 抓绒内胆", "高原防护" to "保湿唇膏 + 葡萄糖口服液")
            "出境必备" -> listOf("出境证件" to "护照 + 签证复印件", "网络支付" to "漫游流量卡 + 外币现金", "电源" to "万能转换插头")
            else -> listOf("证件交通" to "身份证 + 学生证", "电子装备" to "充电宝 + 多口快充头", "药品应急" to "肠胃药 + 晕车贴")
        }
        dao.upsertChecklist(
            entries.map { (cat, title) ->
                ChecklistItemEntity("chk_${UUID.randomUUID().toString().take(8)}", tripId, cat, title, assignee.name, assignee.emoji, false)
            }
        )
    }

    suspend fun cycleChecklistAssignee(item: ChecklistItemUiModel, members: List<TripMember>) {
        if (members.isEmpty()) return
        val curIdx = members.indexOfFirst { it.name == item.assigneeName }
        val next = members[(curIdx + 1) % members.size]
        dao.upsertChecklistItem(
            ChecklistItemEntity(item.id, item.tripId, item.category, item.title, next.name, next.emoji, item.isChecked)
        )
    }

    suspend fun addChecklistItem(tripId: String, category: String, title: String, assignee: TripMember) {
        dao.upsertChecklistItem(
            ChecklistItemEntity("chk_${UUID.randomUUID().toString().take(8)}", tripId, category, title, assignee.name, assignee.emoji, false)
        )
    }

    // ---------- 多币种 AA 记账与最少转账结算 ----------
    suspend fun addExpense(
        tripId: String,
        title: String,
        category: String,
        amount: Double,
        currency: String,
        payerName: String,
        participants: List<String>
    ) {
        val rate = currencyRatesToCny[currency.uppercase()] ?: 1.0
        val cny = ((amount * rate) * 100.0).roundToInt() / 100.0
        dao.upsertExpense(
            TripExpenseEntity(
                id = "exp_${UUID.randomUUID().toString().take(8)}",
                tripId = tripId,
                title = title.trim(),
                category = category,
                amount = amount,
                currency = currency.uppercase(),
                amountCny = cny,
                payerName = payerName,
                participantsCsv = participants.ifEmpty { listOf(payerName) }.joinToString("|"),
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteExpense(expenseId: String) {
        dao.deleteExpense(expenseId)
    }

    fun computeAaSettlements(expenses: List<TripExpenseUiModel>): List<SettlementTransfer> {
        val paid = mutableMapOf<String, Double>()
        val owed = mutableMapOf<String, Double>()
        for (e in expenses) {
            paid[e.payerName] = (paid[e.payerName] ?: 0.0) + e.amountCny
            val people = e.participants.ifEmpty { listOf(e.payerName) }
            val share = e.amountCny / people.size
            for (p in people) {
                owed[p] = (owed[p] ?: 0.0) + share
            }
        }
        val names = (paid.keys + owed.keys).distinct()
        val creditors = mutableListOf<Pair<String, Double>>()
        val debtors = mutableListOf<Pair<String, Double>>()
        for (n in names) {
            val net = (paid[n] ?: 0.0) - (owed[n] ?: 0.0)
            if (net > 0.5) creditors.add(n to net)
            else if (net < -0.5) debtors.add(n to -net)
        }
        creditors.sortByDescending { it.second }
        debtors.sortByDescending { it.second }

        val transfers = mutableListOf<SettlementTransfer>()
        var ci = 0
        var di = 0
        while (ci < creditors.size && di < debtors.size) {
            val (cName, cAmt) = creditors[ci]
            val (dName, dAmt) = debtors[di]
            val pay = minOf(cAmt, dAmt)
            val rounded = (pay * 100.0).roundToInt() / 100.0
            if (rounded > 0.01) {
                transfers.add(SettlementTransfer(fromName = dName, toName = cName, amountCny = rounded))
            }
            creditors[ci] = cName to (cAmt - pay)
            debtors[di] = dName to (dAmt - pay)
            if (creditors[ci].second <= 0.5) ci++
            if (debtors[di].second <= 0.5) di++
        }
        return transfers
    }

    suspend fun addAiPoiToTrip(tripId: String, messageId: String, poiId: String, name: String, type: EventType, lat: Double, lng: Double, note: String) {
        addEvent(tripId, 1, name, type, "14:00", note, lat, lng, poiId, "AI 搭子")
        dao.insertAiAddedPlace(AiAddedPlaceEntity(journeyId = tripId, messageUuid = messageId, placeId = poiId))
    }

    suspend fun getOrComputeRoute(from: TripEventUiModel, to: TripEventUiModel): RouteSegmentInfo {
        val travelType = 1
        val cached = dao.findRoute(from.poiId, to.poiId, travelType)
        val now = System.currentTimeMillis()
        if (cached != null && now - cached.updateTime < 7L * 24 * 3600 * 1000) {
            return RouteSegmentInfo(
                originPoiId = from.poiId,
                destPoiId = to.poiId,
                travelLabel = if (cached.distanceMeters < 1500) "步行" else "打车",
                distanceMeters = cached.distanceMeters,
                durationMinutes = (cached.durationSeconds / 60).coerceAtLeast(3),
                fromCache = true
            )
        }
        val dist = haversineMeters(from.lat, from.lng, to.lat, to.lng).coerceAtLeast(350)
        val speedMps = if (dist < 1500) 1.3 else 8.5
        val durationSec = (dist / speedMps).roundToInt().coerceAtLeast(180)
        dao.insertRoute(
            RouteCacheEntity(
                originPoiId = from.poiId,
                destPoiId = to.poiId,
                travelType = travelType,
                distanceMeters = dist,
                durationSeconds = durationSec,
                polylineJson = "[[${from.lat},${from.lng}],[${to.lat},${to.lng}]]",
                updateTime = now
            )
        )
        return RouteSegmentInfo(
            originPoiId = from.poiId,
            destPoiId = to.poiId,
            travelLabel = if (dist < 1500) "步行" else "打车",
            distanceMeters = dist,
            durationMinutes = (durationSec / 60).coerceAtLeast(3),
            fromCache = false
        )
    }

    private fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Int {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        return (2 * r * atan2(sqrt(a), sqrt(1 - a))).roundToInt()
    }

    private fun TripEntity.toUi(): TripUiModel = TripUiModel(
        id, title, cityName, coverEmoji, daysCount, styleTag, inviteCode, isPublic,
        forkedFromAuthor, likeCount, isLiked, forkCount, decodeMembers(membersJson)
    )

    private fun defaultMembers() = listOf(
        TripMember("u1", "我", "🐻", 0xFFFFE066, "OWNER", true, 1),
        TripMember("u2", "桃子", "🍑", 0xFFFFDCD5, "EDITOR", true, 1),
        TripMember("u3", "阿宇", "🦊", 0xFFA8D8EA, "EDITOR", true, 2),
        TripMember("u4", "丸子", "🍡", 0xFFA8E6CF, "EDITOR", false, 1)
    )

    private fun encodeMembers(list: List<TripMember>): String =
        list.joinToString("|") { "${it.id},${it.name},${it.emoji},${it.avatarBgHex},${it.role},${it.isOnline},${it.viewingDay}" }

    private fun decodeMembers(raw: String): List<TripMember> {
        if (raw.isBlank()) return defaultMembers()
        return raw.split("|").mapNotNull { part ->
            val p = part.split(",")
            if (p.size < 7) null
            else TripMember(p[0], p[1], p[2], p[3].toLongOrNull() ?: 0xFFFFE066, p[4], p[5].toBoolean(), p[6].toIntOrNull() ?: 1)
        }
    }

    companion object {
        val currencyRatesToCny = mapOf(
            "CNY" to 1.0,
            "JPY" to 0.048,
            "USD" to 7.22,
            "EUR" to 7.82,
            "HKD" to 0.92,
            "THB" to 0.21
        )

        val cityCoordsMap = mapOf(
            "大理" to (25.7145 to 100.1932),
            "成都" to (30.6586 to 104.0648),
            "厦门" to (24.4420 to 118.1100),
            "万宁" to (18.6221 to 110.2035),
            "阿勒泰" to (48.5750 to 87.4410),
            "京都" to (35.0116 to 135.7681),
            "上海" to (31.2304 to 121.4737),
            "北京" to (39.9042 to 116.4074),
            "重庆" to (29.5630 to 106.5516),
            "杭州" to (30.2741 to 120.1551),
            "青岛" to (36.0671 to 120.3826),
            "西安" to (34.3416 to 108.9398),
            "拉萨" to (29.6500 to 91.1000)
        )
    }

    private fun seedPlazaPins(): List<PlazaMapPin> = listOf(
        PlazaMapPin(
            id = "pin_dayanta",
            tripTitle = "大雁塔北广场 · 盛唐音乐喷泉",
            shortTitle = "大雁塔北广场",
            cityName = "西安·曲江",
            spotCategory = "景点打卡",
            addressHint = "慈恩路与雁塔北路交汇",
            cardBgHex = 0xFFFFF6E6,
            cardAccentHex = 0xFFD9821E,
            coverDrawableName = "spot_dayanta",
            imageSources = listOf("res:spot_dayanta", "res:spot_datang", "res:spot_rooftop"),
            landmarkEmoji = "🏯",
            lat = 34.2224,
            lng = 108.9642,
            authorName = "长安阿梨",
            authorEmoji = "🏮",
            teammateEmojis = listOf("🏮", "🍑", "🐻"),
            styleTag = "景点打卡",
            daysCount = 1,
            highlightNote = "傍晚 19:00 蓝调时刻来大雁塔北广场看音乐喷泉真的太绝了！站在广场东侧阶梯上，古塔剪影配金色水幕完全没有遮挡，拍完顺路拐去慈恩镇茶馆喝杯桂花乌龙歇脚～",
            aiScanSummary = "AI 已从正文中识别出 2 处具体打卡点",
            likeCount = 924,
            bookmarkCount = 312,
            forkCount = 318,
            comments = listOf(
                PostComment("pc1", "桃子汽水", "喷泉 19:00 和 21:00 各有一场，提前 15 分钟占位最稳～", "25分钟前")
            ),
            sampleStops = listOf(
                SampleStop(1, "大雁塔北广场音乐喷泉", EventType.PLAY, 34.2224, 108.9642, "19:00", "蓝调时刻拍古塔与水幕"),
                SampleStop(1, "慈恩镇长安茶馆", EventType.RESTAURANT, 34.2202, 108.9658, "20:00", "歇脚喝桂花乌龙")
            )
        ),
        PlazaMapPin(
            id = "pin_datang_box",
            tripTitle = "大唐不夜城 · 盛唐密盒主街",
            shortTitle = "盛唐密盒主街",
            cityName = "西安·曲江",
            spotCategory = "必逛街区",
            addressHint = "慈恩东路大唐不夜城步行街",
            cardBgHex = 0xFFFFECEA,
            cardAccentHex = 0xFFE04843,
            coverDrawableName = "spot_datang",
            imageSources = listOf("res:spot_datang", "res:spot_changan12", "res:spot_furong", "res:spot_dayanta"),
            landmarkEmoji = "🏮",
            lat = 34.2122,
            lng = 108.9642,
            authorName = "长安阿梨",
            authorEmoji = "🏮",
            teammateEmojis = listOf("🏮", "🏄"),
            styleTag = "必逛街区",
            daysCount = 1,
            highlightNote = "整条诗词灯廊在 19:30 亮灯那一刻真的像梦回大唐！沿着大唐不夜城步行街往南走，20:30 蹲一场盛唐密盒互动，两位老师接梗笑死人，旁边还能偶遇不倒翁小姐姐。",
            aiScanSummary = "AI 已从正文中识别出 2 处具体打卡点",
            likeCount = 1280,
            bookmarkCount = 496,
            forkCount = 512,
            comments = listOf(
                PostComment("pc2", "浪花阿哲", "20:30 那场密盒包袱最密，手机拍夜景记得拉低一点曝光！", "1小时前")
            ),
            sampleStops = listOf(
                SampleStop(1, "大唐不夜城诗词灯廊", EventType.WALKING, 34.2122, 108.9642, "19:30", "一路逛拍唐风灯笼街"),
                SampleStop(1, "盛唐密盒演出舞台", EventType.PLAY, 34.2108, 108.9644, "20:30", "现场互动答题赢小礼物")
            )
        ),
        PlazaMapPin(
            id = "pin_changan12",
            tripTitle = "长安十二时辰 · 沉浸唐风市井",
            shortTitle = "长安十二时辰",
            cityName = "西安·曲江",
            spotCategory = "必逛街区",
            addressHint = "曼蒂广场东侧主题街区",
            cardBgHex = 0xFFF2EEFF,
            cardAccentHex = 0xFF6B5CE7,
            coverDrawableName = "spot_changan12",
            imageSources = listOf("res:spot_changan12", "res:spot_datang", "res:spot_roujiamo"),
            landmarkEmoji = "🎭",
            lat = 34.2156,
            lng = 108.9698,
            authorName = "桃子汽水",
            authorEmoji = "🍑",
            teammateEmojis = listOf("🍑", "🍡"),
            styleTag = "必逛街区",
            daysCount = 1,
            highlightNote = "室外晒的话直接钻进长安十二时辰主题街区！室内恒温还原唐风市集，负一楼霓裳羽衣舞和二楼回廊俯拍上元灯楼都超级出片，逛累了来一碗许鹤子胡饼配桂花冰酪。",
            aiScanSummary = "AI 已从正文中识别出 2 处具体打卡点",
            likeCount = 786,
            bookmarkCount = 264,
            forkCount = 294,
            comments = listOf(
                PostComment("pc3", "糯米团子", "二楼回廊俯拍大厅花灯真的像穿越进剧里！", "2小时前")
            ),
            sampleStops = listOf(
                SampleStop(1, "长安十二时辰主题街区", EventType.PLAY, 34.2156, 108.9698, "14:30", "领通宝玩沉浸剧本任务"),
                SampleStop(1, "许鹤子胡饼 & 唐风冰酪", EventType.RESTAURANT, 34.2152, 108.9695, "16:30", "逛累了吃一碗桂花冰酪")
            )
        ),
        PlazaMapPin(
            id = "pin_qujiang_coffee",
            tripTitle = "在曲江拐角晒了一下午太阳",
            shortTitle = "曲江隐世咖啡",
            cityName = "西安·曲江",
            spotCategory = "宝藏小店",
            addressHint = "芙蓉南路曲江书城西巷",
            cardBgHex = 0xFFE6F8F1,
            cardAccentHex = 0xFF1A966E,
            coverDrawableName = "spot_coffee",
            imageSources = listOf("res:spot_coffee", "res:spot_rooftop"),
            landmarkEmoji = "☕",
            lat = 34.2082,
            lng = 108.9696,
            authorName = "松果酱",
            authorEmoji = "🐿️",
            teammateEmojis = listOf("🐿️", "🐻"),
            styleTag = "宝藏小店",
            daysCount = 1,
            highlightNote = "不想去人挤人的地方，下午窝在落地窗边听黑胶写手账，点了一杯桂花味拿铁，微风吹过院子里的银杏叶，整个人都被治愈到了。",
            aiScanSummary = null, // 纯图文随笔（不含具体攻略地点），展示原生文字与多图，不强行弹出打卡推荐框
            likeCount = 542,
            bookmarkCount = 148,
            forkCount = 178,
            comments = listOf(
                PostComment("pc4", "小熊漫游家", "光影太温柔了！好喜欢这种慢悠悠的午后氛围～", "3小时前")
            ),
            sampleStops = emptyList()
        ),
        PlazaMapPin(
            id = "pin_furong",
            tripTitle = "大唐芙蓉园 · 紫云楼湖畔机位",
            shortTitle = "紫云楼夜景",
            cityName = "西安·曲江",
            spotCategory = "拍照机位",
            addressHint = "芙蓉西路御苑门内湖东",
            cardBgHex = 0xFFE8F4FF,
            cardAccentHex = 0xFF2878DA,
            coverDrawableName = "spot_furong",
            imageSources = listOf("res:spot_furong", "res:spot_datang", "res:spot_dayanta"),
            landmarkEmoji = "🌉",
            lat = 34.2128,
            lng = 108.9762,
            authorName = "浪花阿哲",
            authorEmoji = "🏄",
            teammateEmojis = listOf("🏄", "🏮"),
            styleTag = "拍照机位",
            daysCount = 1,
            highlightNote = "从御苑门进大唐芙蓉园，20:00 走到紫云楼对面湖畔栈桥，平静湖面把金色楼阁完整倒映出来，手机开 3 倍长焦拍夜景简直像电影画面！",
            aiScanSummary = "AI 已从正文中识别出 1 处具体打卡点",
            likeCount = 673,
            bookmarkCount = 219,
            forkCount = 241,
            comments = listOf(
                PostComment("pc5", "长安阿梨", "西门御苑门进最省腿，顺时针绕湖一圈全是机位～", "昨天")
            ),
            sampleStops = listOf(
                SampleStop(1, "大唐芙蓉园紫云楼夜游", EventType.PLAY, 34.2128, 108.9762, "20:00", "拍水面倒影与古建灯光")
            )
        ),
        PlazaMapPin(
            id = "pin_joycity_rooftop",
            tripTitle = "大悦城 4F 天台 · 悟空与大雁塔",
            shortTitle = "大悦城天台机位",
            cityName = "西安·曲江",
            spotCategory = "拍照机位",
            addressHint = "慈恩西路西安大悦城4楼观景台",
            cardBgHex = 0xFFFEEEF5,
            cardAccentHex = 0xFFD64584,
            coverDrawableName = "spot_rooftop",
            imageSources = listOf("res:spot_rooftop", "res:spot_dayanta"),
            landmarkEmoji = "📸",
            lat = 34.2176,
            lng = 108.9588,
            authorName = "糯米团子",
            authorEmoji = "🍡",
            teammateEmojis = listOf("🍡", "🍑"),
            styleTag = "拍照机位",
            daysCount = 1,
            highlightNote = "免费观景宝藏天台！从西安大悦城 3 号门直梯上 4 楼观景台，17:45 黄金日落时分能和悟空雕塑、大雁塔完美同框，楼下顺手买杯茶话弄边走边拍。",
            aiScanSummary = "AI 已从正文中识别出 1 处具体打卡点",
            likeCount = 1045,
            bookmarkCount = 408,
            forkCount = 468,
            comments = listOf(
                PostComment("pc6", "辣妹小橘", "3号门直梯上4楼最快，日落前 20 分钟光线最柔！", "40分钟前")
            ),
            sampleStops = listOf(
                SampleStop(1, "大悦城4F悟空观景台", EventType.PLAY, 34.2176, 108.9588, "17:45", "黄金时刻拍大雁塔全景")
            )
        ),
        PlazaMapPin(
            id = "pin_roujiamo_alley",
            tripTitle = "翠华路小巷 · 现烤酥皮肉夹馍",
            shortTitle = "翠华路肉夹馍",
            cityName = "西安·曲江",
            spotCategory = "美食小巷",
            addressHint = "翠华南路老街转角食铺",
            cardBgHex = 0xFFFFF1E4,
            cardAccentHex = 0xFFD66522,
            coverDrawableName = "spot_roujiamo",
            imageSources = listOf("res:spot_roujiamo", "res:spot_coffee"),
            landmarkEmoji = "🥙",
            lat = 34.2116,
            lng = 108.9574,
            authorName = "辣妹小橘",
            authorEmoji = "🍊",
            teammateEmojis = listOf("🍊", "🦊"),
            styleTag = "美食小巷",
            daysCount = 1,
            highlightNote = "避开主街网红排队店！往西多走 5 分钟到翠华路老街转角，这家本地人吃 20 年的老米家腊汁肉夹馍白吉馍酥到掉渣，配一瓶冰峰和热丸子汤幸福感爆棚！",
            aiScanSummary = "AI 已从正文中识别出 1 处具体打卡点",
            likeCount = 815,
            bookmarkCount = 342,
            forkCount = 356,
            comments = listOf(
                PostComment("pc7", "阿宇", "一定要点肥瘦相间的优质馍，再加一碗热乎乎的丸子汤！", "3小时前")
            ),
            sampleStops = listOf(
                SampleStop(1, "翠华路老米家腊汁肉夹馍", EventType.RESTAURANT, 34.2116, 108.9574, "12:15", "优质肉夹馍+冰峰+凉皮")
            )
        )
    )

    private fun seedFootprints(): List<FootprintCity> = listOf(
        FootprintCity("西安", "🏮", 34.2128, 108.9642, 4, listOf("长安阿梨" to "🏮", "桃子" to "🍑")),
        FootprintCity("大理", "⛵", 25.7145, 100.1932, 3, listOf("桃子" to "🍑", "阿宇" to "🦊")),
        FootprintCity("成都", "🐼", 30.6586, 104.0648, 2, listOf("丸子" to "🍡")),
        FootprintCity("厦门", "🌊", 24.4420, 118.1100, 2, listOf("桃子" to "🍑")),
        FootprintCity("万宁", "🏄", 18.6221, 110.2035, 1, listOf("浪花阿哲" to "🏄"))
    )

    private fun fallbackUsers(): List<BackendUser> = listOf(
        BackendUser("usr_bear", "bear", "小熊漫游家", "🐻", "喜欢慢节奏街区探索与手账记录", "西安", listOf("必逛街区", "宝藏小店"), 0),
        BackendUser("usr_ali", "ali", "长安阿梨", "🏮", "西安本地土著，带你逛遍曲江隐世小店", "西安", listOf("美食小巷", "拍照机位"), 1),
        BackendUser("usr_peach", "peach", "桃子汽水", "🍑", "周末特种兵 & 咖啡地图收藏者", "杭州", listOf("宝藏小店", "咖啡探店"), 2),
        BackendUser("usr_fox", "fox", "阿宇", "🦊", "自驾规划狂魔 & AA 记账担当", "上海", listOf("自驾公路", "搭子热议"), 3),
        BackendUser("usr_mochi", "mochi", "糯米团子", "🍡", "拍照机位与铁道旅行爱好者", "北京", listOf("拍照机位", "美食小巷"), 4),
        BackendUser("usr_azhe", "azhe", "浪花阿哲", "🏄", "万宁冲浪教练 & 城市夜拍爱好者", "西安", listOf("拍照机位", "海岛放空"), 1),
        BackendUser("usr_songguo", "songguo", "松果酱", "🐿️", "独立书店与胶片摄影收集狂", "成都", listOf("宝藏小店", "胶片手账"), 2),
        BackendUser("usr_juzi", "juzi", "辣妹小橘", "🍊", "哪有好吃的串串和肉夹馍哪就有我", "成都", listOf("美食小巷", "街头觅食"), 0)
    )

    private fun fallbackChatRooms(): List<ChatRoomUiModel> {
        val users = fallbackUsers().associateBy { it.id }
        return listOf(
            ChatRoomUiModel(
                id = "cht_grp_xian",
                roomType = "GROUP",
                name = "大唐不夜城周末夜逛小分队",
                ownerId = "usr_bear",
                members = listOfNotNull(users["usr_bear"], users["usr_ali"], users["usr_peach"], users["usr_azhe"]),
                lastMessage = "我带了 35mm 定焦，曲江书城旁边那家隐世咖啡门口超好拍！",
                lastSenderName = "浪花阿哲",
                lastTime = "20:15",
                unreadCount = 2
            ),
            ChatRoomUiModel(
                id = "cht_dm_ali",
                roomType = "DIRECT",
                name = "长安阿梨",
                ownerId = "usr_bear",
                members = listOfNotNull(users["usr_bear"], users["usr_ali"]),
                lastMessage = "嗨小熊！你到大唐不夜城附近直接找我，长安十二时辰里边的冰酪我请你吃",
                lastSenderName = "长安阿梨",
                lastTime = "19:58",
                unreadCount = 1
            ),
            ChatRoomUiModel(
                id = "cht_grp_dali",
                roomType = "GROUP",
                name = "大理洱海追风 4 人组",
                ownerId = "usr_bear",
                members = listOfNotNull(users["usr_bear"], users["usr_peach"], users["usr_fox"], users["usr_mochi"]),
                lastMessage = "收到！明天下午 5 点 S 弯日落不见不散",
                lastSenderName = "糯米团子",
                lastTime = "18:42"
            ),
            ChatRoomUiModel(
                id = "cht_dm_peach",
                roomType = "DIRECT",
                name = "桃子汽水",
                ownerId = "usr_bear",
                members = listOfNotNull(users["usr_bear"], users["usr_peach"]),
                lastMessage = "我刚把曲江几个宝藏小店标在首页地图上了，快点卡片看看！",
                lastSenderName = "桃子汽水",
                lastTime = "17:20"
            ),
            ChatRoomUiModel(
                id = "cht_dm_fox",
                roomType = "DIRECT",
                name = "阿宇",
                ownerId = "usr_bear",
                members = listOfNotNull(users["usr_bear"], users["usr_fox"]),
                lastMessage = "周末去西安的高铁票买好了吗？要不要建个行程房一起排",
                lastSenderName = "阿宇",
                lastTime = "昨天"
            )
        )
    }

    private fun fallbackChatMessages(): Map<String, List<ChatMessageUiModel>> = mapOf(
        "cht_grp_xian" to listOf(
            ChatMessageUiModel("m1", "cht_grp_xian", "usr_ali", "长安阿梨", "TEXT", "今晚 7 点半盛唐密盒开演，大家先在大悦城天台拍大雁塔日落吧！", "19:40"),
            ChatMessageUiModel("m2", "cht_grp_xian", "usr_peach", "桃子汽水", "TEXT", "好耶！拍完我带大家去翠华路拐角吃现烤腊汁肉夹馍～", "19:52"),
            ChatMessageUiModel("m3", "cht_grp_xian", "usr_azhe", "浪花阿哲", "TEXT", "我带了 35mm 定焦，曲江书城旁边那家隐世咖啡门口超好拍！", "20:15")
        ),
        "cht_dm_ali" to listOf(
            ChatMessageUiModel("m4", "cht_dm_ali", "usr_ali", "长安阿梨", "TEXT", "嗨小熊！你到大唐不夜城附近直接找我，长安十二时辰里边的冰酪我请你吃", "19:58")
        ),
        "cht_grp_dali" to listOf(
            ChatMessageUiModel("m5", "cht_grp_dali", "usr_fox", "阿宇", "TEXT", "大理民宿的 2 晚房费我已经记进 AA 账本啦，大家可以随时看", "18:30"),
            ChatMessageUiModel("m6", "cht_grp_dali", "usr_mochi", "糯米团子", "TEXT", "收到！明天下午 5 点 S 弯日落不见不散", "18:42")
        ),
        "cht_dm_peach" to listOf(
            ChatMessageUiModel("m7", "cht_dm_peach", "usr_peach", "桃子汽水", "TEXT", "我刚把曲江几个宝藏小店标在首页地图上了，快点卡片看看！", "17:20")
        ),
        "cht_dm_fox" to listOf(
            ChatMessageUiModel("m8", "cht_dm_fox", "usr_fox", "阿宇", "TEXT", "周末去西安的高铁票买好了吗？要不要建个行程房一起排", "昨天")
        )
    )
}
