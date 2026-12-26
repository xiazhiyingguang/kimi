package com.wanderpop.app.data.remote

import com.wanderpop.app.data.model.AiSuggestedPoi
import com.wanderpop.app.data.model.BackendUser
import com.wanderpop.app.data.model.ChatMessageUiModel
import com.wanderpop.app.data.model.ChatRoomUiModel
import com.wanderpop.app.data.model.EventType
import com.wanderpop.app.data.model.FootprintCity
import com.wanderpop.app.data.model.PlazaMapPin
import com.wanderpop.app.data.model.PostComment
import com.wanderpop.app.data.model.SampleStop
import com.wanderpop.app.data.model.SpotBucket
import com.wanderpop.app.data.model.UserPublicProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.BufferedReader
import java.util.concurrent.TimeUnit

object WanderPopApiClient {
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .writeTimeout(6, TimeUnit.SECONDS)
        .build()

    private val aiClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private fun String.cleanUrl(): String = trim().trimEnd('/')

    private fun parseUser(obj: JsonObject, indexHint: Int = 0): BackendUser {
        val tags = obj["travel_taste_tags"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()
        val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: ""
        val fps = obj["footprints"]?.jsonArray?.mapNotNull { el ->
            runCatching {
                val o = el.jsonObject
                FootprintCity(
                    cityName = o["city_name"]?.jsonPrimitive?.contentOrNull ?: "",
                    emoji = o["emoji"]?.jsonPrimitive?.contentOrNull ?: "📍",
                    lat = o["lat"]?.jsonPrimitive?.doubleOrNull ?: 34.2128,
                    lng = o["lng"]?.jsonPrimitive?.doubleOrNull ?: 108.9642,
                    visitCount = o["visit_count"]?.jsonPrimitive?.intOrNull ?: 1,
                    friendsAlsoVisited = emptyList()
                )
            }.getOrNull()
        }?.filter { it.cityName.isNotBlank() } ?: emptyList()
        return BackendUser(
            id = id,
            username = obj["username"]?.jsonPrimitive?.contentOrNull ?: "",
            nickname = obj["nickname"]?.jsonPrimitive?.contentOrNull ?: "旅友",
            avatarEmoji = obj["avatar_emoji"]?.jsonPrimitive?.contentOrNull ?: "🐻",
            bio = obj["bio"]?.jsonPrimitive?.contentOrNull ?: "",
            homeCity = obj["home_city"]?.jsonPrimitive?.contentOrNull ?: "西安",
            tasteTags = tags,
            colorIndex = kotlin.math.abs(id.hashCode() + indexHint) % 5,
            footprints = fps
        )
    }

    private fun parseRoom(obj: JsonObject): ChatRoomUiModel {
        val members = obj["members"]?.jsonArray?.mapIndexedNotNull { idx, el ->
            runCatching { parseUser(el.jsonObject, idx) }.getOrNull()
        } ?: emptyList()
        return ChatRoomUiModel(
            id = obj["id"]?.jsonPrimitive?.contentOrNull ?: "",
            roomType = obj["room_type"]?.jsonPrimitive?.contentOrNull ?: "DIRECT",
            name = obj["name"]?.jsonPrimitive?.contentOrNull ?: "新聊天",
            ownerId = obj["owner_id"]?.jsonPrimitive?.contentOrNull ?: "",
            members = members,
            lastMessage = obj["last_message"]?.jsonPrimitive?.contentOrNull ?: "",
            lastSenderName = obj["last_sender_name"]?.jsonPrimitive?.contentOrNull ?: "",
            lastTime = obj["last_time"]?.jsonPrimitive?.contentOrNull ?: ""
        )
    }

    private fun parseMessage(obj: JsonObject): ChatMessageUiModel = ChatMessageUiModel(
        id = obj["id"]?.jsonPrimitive?.contentOrNull ?: "",
        roomId = obj["room_id"]?.jsonPrimitive?.contentOrNull ?: "",
        senderId = obj["sender_id"]?.jsonPrimitive?.contentOrNull ?: "",
        senderName = obj["sender_name"]?.jsonPrimitive?.contentOrNull ?: "旅友",
        msgType = obj["msg_type"]?.jsonPrimitive?.contentOrNull ?: "TEXT",
        content = obj["content"]?.jsonPrimitive?.contentOrNull ?: "",
        timeText = obj["time_text"]?.jsonPrimitive?.contentOrNull ?: "刚刚"
    )

    suspend fun login(baseUrl: String, username: String, password: String): Result<Pair<String, BackendUser>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = buildJsonObject {
                    put("username", JsonPrimitive(username))
                    put("password", JsonPrimitive(password))
                }.toString()
                val req = Request.Builder()
                    .url("${baseUrl.cleanUrl()}/api/v1/auth/login")
                    .post(payload.toRequestBody(jsonMedia))
                    .build()
                client.newCall(req).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("登录失败 (HTTP ${resp.code})")
                    val root = json.parseToJsonElement(text).jsonObject
                    val token = root["access_token"]?.jsonPrimitive?.content ?: error("缺少 token")
                    val user = parseUser(root["user"]!!.jsonObject)
                    token to user
                }
            }
        }

    suspend fun register(
        baseUrl: String,
        username: String,
        password: String,
        nickname: String
    ): Result<Pair<String, BackendUser>> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("username", JsonPrimitive(username))
                put("password", JsonPrimitive(password))
                put("nickname", JsonPrimitive(nickname))
            }.toString()
            val req = Request.Builder()
                .url("${baseUrl.cleanUrl()}/api/v1/auth/register")
                .post(payload.toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error(if (resp.code == 409) "用户名已存在" else "注册失败 (HTTP ${resp.code})")
                val root = json.parseToJsonElement(text).jsonObject
                val token = root["access_token"]?.jsonPrimitive?.content ?: error("缺少 token")
                val user = parseUser(root["user"]!!.jsonObject)
                token to user
            }
        }
    }

    suspend fun fetchUsers(baseUrl: String): Result<List<BackendUser>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${baseUrl.cleanUrl()}/api/v1/auth/users").get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                root["items"]?.jsonArray?.mapIndexed { idx, el -> parseUser(el.jsonObject, idx) } ?: emptyList()
            }
        }
    }

    suspend fun updateProfile(
        baseUrl: String,
        token: String,
        nickname: String,
        bio: String,
        homeCity: String,
        tasteTags: List<String>
    ): Result<BackendUser> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("nickname", JsonPrimitive(nickname))
                put("bio", JsonPrimitive(bio))
                put("home_city", JsonPrimitive(homeCity))
                put("travel_taste_tags", buildJsonArray { tasteTags.forEach { add(JsonPrimitive(it)) } })
            }.toString()
            val req = Request.Builder()
                .url("${baseUrl.cleanUrl()}/api/v1/auth/me")
                .addHeader("Authorization", "Bearer $token")
                .patch(payload.toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                parseUser(json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject)
            }
        }
    }

    suspend fun fetchChats(baseUrl: String, token: String): Result<List<ChatRoomUiModel>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${baseUrl.cleanUrl()}/api/v1/chats")
                    .addHeader("Authorization", "Bearer $token")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                    root["items"]?.jsonArray?.map { parseRoom(it.jsonObject) } ?: emptyList()
                }
            }
        }

    suspend fun openDirectChat(baseUrl: String, token: String, targetUserId: String): Result<ChatRoomUiModel> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = buildJsonObject { put("target_user_id", JsonPrimitive(targetUserId)) }.toString()
                val req = Request.Builder()
                    .url("${baseUrl.cleanUrl()}/api/v1/chats/direct")
                    .addHeader("Authorization", "Bearer $token")
                    .post(payload.toRequestBody(jsonMedia))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    parseRoom(json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject)
                }
            }
        }

    suspend fun createGroupChat(
        baseUrl: String,
        token: String,
        name: String,
        memberUserIds: List<String>
    ): Result<ChatRoomUiModel> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("name", JsonPrimitive(name))
                put("member_user_ids", buildJsonArray { memberUserIds.forEach { add(JsonPrimitive(it)) } })
            }.toString()
            val req = Request.Builder()
                .url("${baseUrl.cleanUrl()}/api/v1/chats/group")
                .addHeader("Authorization", "Bearer $token")
                .post(payload.toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                parseRoom(json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject)
            }
        }
    }

    suspend fun addGroupMembers(
        baseUrl: String,
        token: String,
        roomId: String,
        userIds: List<String>
    ): Result<ChatRoomUiModel> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("user_ids", buildJsonArray { userIds.forEach { add(JsonPrimitive(it)) } })
            }.toString()
            val req = Request.Builder()
                .url("${baseUrl.cleanUrl()}/api/v1/chats/$roomId/members")
                .addHeader("Authorization", "Bearer $token")
                .post(payload.toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                parseRoom(json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject)
            }
        }
    }

    suspend fun renameGroup(
        baseUrl: String,
        token: String,
        roomId: String,
        name: String
    ): Result<ChatRoomUiModel> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject { put("name", JsonPrimitive(name)) }.toString()
            val req = Request.Builder()
                .url("${baseUrl.cleanUrl()}/api/v1/chats/$roomId")
                .addHeader("Authorization", "Bearer $token")
                .patch(payload.toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                parseRoom(json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject)
            }
        }
    }

    suspend fun fetchMessages(baseUrl: String, token: String, roomId: String): Result<List<ChatMessageUiModel>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${baseUrl.cleanUrl()}/api/v1/chats/$roomId/messages")
                    .addHeader("Authorization", "Bearer $token")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                    root["items"]?.jsonArray?.map { parseMessage(it.jsonObject) } ?: emptyList()
                }
            }
        }

    suspend fun fetchUserPublicProfile(baseUrl: String, targetUserId: String): Result<UserPublicProfile> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${baseUrl.cleanUrl()}/api/v1/auth/users/$targetUserId/profile")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                    val user = parseUser(root["user"]!!.jsonObject)
                    val fps = root["footprints"]?.jsonArray?.map { el ->
                        val o = el.jsonObject
                        FootprintCity(
                            cityName = o["city_name"]?.jsonPrimitive?.contentOrNull ?: "",
                            emoji = o["emoji"]?.jsonPrimitive?.contentOrNull ?: "📍",
                            lat = o["lat"]?.jsonPrimitive?.doubleOrNull ?: 34.2128,
                            lng = o["lng"]?.jsonPrimitive?.doubleOrNull ?: 108.9642,
                            visitCount = o["visit_count"]?.jsonPrimitive?.intOrNull ?: 1,
                            friendsAlsoVisited = emptyList()
                        )
                    } ?: emptyList()
                    UserPublicProfile(
                        user = user,
                        followerCount = root["follower_count"]?.jsonPrimitive?.intOrNull ?: 0,
                        followingCount = root["following_count"]?.jsonPrimitive?.intOrNull ?: 0,
                        footprints = fps
                    )
                }
            }
        }

    suspend fun clearMessages(baseUrl: String, token: String, roomId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${baseUrl.cleanUrl()}/api/v1/chats/$roomId/messages")
                    .addHeader("Authorization", "Bearer $token")
                    .delete()
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                }
            }
        }

    suspend fun sendMessage(
        baseUrl: String,
        token: String,
        roomId: String,
        content: String,
        msgType: String = "TEXT"
    ): Result<ChatMessageUiModel> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("content", JsonPrimitive(content))
                put("msg_type", JsonPrimitive(msgType))
            }.toString()
            val req = Request.Builder()
                .url("${baseUrl.cleanUrl()}/api/v1/chats/$roomId/messages")
                .addHeader("Authorization", "Bearer $token")
                .post(payload.toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                parseMessage(json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject)
            }
        }
    }

    // ---------- 后端代理 DeepSeek AI 能力（前端零密钥暴露） ----------
    data class ParsedTravelNoteResult(
        val detectedCity: String,
        val suggestedTitle: String,
        val suggestedDays: Int,
        val stops: List<SampleStop>
    )

    data class ScannedPostResult(
        val hasSpots: Boolean,
        val summary: String?,
        val stops: List<SampleStop>
    )

    suspend fun streamBackendAiChat(
        baseUrl: String,
        token: String,
        prompt: String,
        tripId: String?,
        onThinking: suspend (String) -> Unit,
        onDelta: suspend (String) -> Unit,
        onPoiList: suspend (messageId: String, city: String, pois: List<AiSuggestedPoi>) -> Unit,
        onJourneyPlan: suspend (title: String, city: String, daysCount: Int, styleTag: String, stops: List<SampleStop>) -> Unit,
        onDone: suspend () -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("prompt", JsonPrimitive(prompt))
                if (!tripId.isNullOrBlank()) put("trip_id", JsonPrimitive(tripId))
            }.toString()
            val req = Request.Builder()
                .url("${baseUrl.cleanUrl()}/api/v1/ai/chat/stream")
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Accept", "text/event-stream")
                .post(payload.toRequestBody(jsonMedia))
                .build()

            aiClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("AI 服务响应异常 (HTTP ${resp.code})")
                val reader: BufferedReader = resp.body?.charStream()?.buffered() ?: error("空响应流")
                var currentEvent = ""
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val cur = line ?: continue
                    when {
                        cur.startsWith("event:") -> currentEvent = cur.removePrefix("event:").trim()
                        cur.startsWith("data:") -> {
                            val dataStr = cur.removePrefix("data:").trim()
                            if (dataStr.isEmpty()) continue
                            runCatching {
                                val obj = json.parseToJsonElement(dataStr).jsonObject
                                when (currentEvent) {
                                    "thinking" -> {
                                        val summary = obj["summary"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                        if (summary.isNotBlank()) withContext(Dispatchers.Main) { onThinking(summary) }
                                    }
                                    "text_delta" -> {
                                        val delta = obj["delta"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                        if (delta.isNotEmpty()) withContext(Dispatchers.Main) { onDelta(delta) }
                                    }
                                    "poi_list_card" -> {
                                        val msgId = obj["message_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                        val city = obj["city"]?.jsonPrimitive?.contentOrNull ?: "目的地"
                                        val pois = obj["pois"]?.jsonArray?.mapNotNull { el ->
                                            val o = el.jsonObject
                                            val name = o["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                                            AiSuggestedPoi(
                                                poiId = o["poi_id"]?.jsonPrimitive?.contentOrNull ?: "poi_${name.hashCode()}",
                                                name = name,
                                                eventType = EventType.fromName(o["event_type"]?.jsonPrimitive?.contentOrNull ?: "PLAY"),
                                                lat = o["lat"]?.jsonPrimitive?.doubleOrNull ?: 34.2148,
                                                lng = o["lng"]?.jsonPrimitive?.doubleOrNull ?: 108.9658,
                                                highlight = o["highlight"]?.jsonPrimitive?.contentOrNull ?: ""
                                            )
                                        } ?: emptyList()
                                        if (pois.isNotEmpty()) withContext(Dispatchers.Main) { onPoiList(msgId, city, pois) }
                                    }
                                    "journey_plan_card" -> {
                                        val title = obj["title"]?.jsonPrimitive?.contentOrNull ?: "AI 定制路线"
                                        val city = obj["city"]?.jsonPrimitive?.contentOrNull ?: "目的地"
                                        val days = obj["days_count"]?.jsonPrimitive?.intOrNull ?: 2
                                        val styleTag = obj["style_tag"]?.jsonPrimitive?.contentOrNull ?: "自由探索"
                                        val stops = obj["stops"]?.jsonArray?.mapNotNull { el ->
                                            val o = el.jsonObject
                                            val t = o["title"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                                            SampleStop(
                                                dayIndex = o["day_index"]?.jsonPrimitive?.intOrNull ?: 1,
                                                title = t,
                                                eventType = EventType.fromName(o["event_type"]?.jsonPrimitive?.contentOrNull ?: "PLAY"),
                                                lat = o["lat"]?.jsonPrimitive?.doubleOrNull ?: 34.2148,
                                                lng = o["lng"]?.jsonPrimitive?.doubleOrNull ?: 108.9658,
                                                startTime = o["start_time"]?.jsonPrimitive?.contentOrNull ?: "10:00",
                                                note = o["note"]?.jsonPrimitive?.contentOrNull ?: ""
                                            )
                                        } ?: emptyList()
                                        if (stops.isNotEmpty()) withContext(Dispatchers.Main) {
                                            onJourneyPlan(title, city, days, styleTag, stops)
                                        }
                                    }
                                    "done" -> withContext(Dispatchers.Main) { onDone() }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    suspend fun parseTravelNoteBackend(
        baseUrl: String,
        token: String,
        rawText: String
    ): Result<ParsedTravelNoteResult> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("raw_text_or_url", JsonPrimitive(rawText))
            }.toString()
            val req = Request.Builder()
                .url("${baseUrl.cleanUrl()}/api/v1/ai/parse-link")
                .addHeader("Authorization", "Bearer $token")
                .post(payload.toRequestBody(jsonMedia))
                .build()
            aiClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                val stops = obj["extracted_pois"]?.jsonArray?.mapNotNull { el ->
                    val o = el.jsonObject
                    val t = o["title"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    SampleStop(
                        dayIndex = o["day_index"]?.jsonPrimitive?.intOrNull ?: 1,
                        title = t,
                        eventType = EventType.fromName(o["event_type"]?.jsonPrimitive?.contentOrNull ?: "PLAY"),
                        lat = o["lat"]?.jsonPrimitive?.doubleOrNull ?: 34.2148,
                        lng = o["lng"]?.jsonPrimitive?.doubleOrNull ?: 108.9658,
                        startTime = o["start_time"]?.jsonPrimitive?.contentOrNull ?: "10:00",
                        note = o["note"]?.jsonPrimitive?.contentOrNull ?: ""
                    )
                } ?: emptyList()
                ParsedTravelNoteResult(
                    detectedCity = obj["detected_city"]?.jsonPrimitive?.contentOrNull ?: "探索目的地",
                    suggestedTitle = obj["suggested_title"]?.jsonPrimitive?.contentOrNull ?: "游记解析路线",
                    suggestedDays = obj["suggested_days"]?.jsonPrimitive?.intOrNull ?: 2,
                    stops = stops
                )
            }
        }
    }

    suspend fun scanPostBackend(
        baseUrl: String,
        token: String,
        title: String,
        bodyText: String,
        fallbackLat: Double,
        fallbackLng: Double
    ): Result<ScannedPostResult> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("title", JsonPrimitive(title))
                put("body_text", JsonPrimitive(bodyText))
                put("fallback_lat", JsonPrimitive(fallbackLat))
                put("fallback_lng", JsonPrimitive(fallbackLng))
            }.toString()
            val req = Request.Builder()
                .url("${baseUrl.cleanUrl()}/api/v1/ai/scan-post")
                .addHeader("Authorization", "Bearer $token")
                .post(payload.toRequestBody(jsonMedia))
                .build()
            aiClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                val hasSpots = obj["has_spots"]?.jsonPrimitive?.booleanOrNull ?: false
                val summary = obj["summary"]?.jsonPrimitive?.contentOrNull
                val stops = obj["spots"]?.jsonArray?.mapNotNull { el ->
                    val o = el.jsonObject
                    val t = o["title"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    SampleStop(
                        dayIndex = o["day_index"]?.jsonPrimitive?.intOrNull ?: 1,
                        title = t,
                        eventType = EventType.fromName(o["event_type"]?.jsonPrimitive?.contentOrNull ?: "PLAY"),
                        lat = o["lat"]?.jsonPrimitive?.doubleOrNull ?: fallbackLat,
                        lng = o["lng"]?.jsonPrimitive?.doubleOrNull ?: fallbackLng,
                        startTime = o["start_time"]?.jsonPrimitive?.contentOrNull ?: "16:30",
                        note = o["note"]?.jsonPrimitive?.contentOrNull ?: ""
                    )
                } ?: emptyList()
                ScannedPostResult(hasSpots = hasSpots && stops.isNotEmpty(), summary = summary, stops = stops)
            }
        }
    }

    // ---------- 真实后端空间地图与多帖数据库接口 (/api/v1/spots/*) ----------
    private fun parseSpotBucket(o: JsonObject): SpotBucket {
        val spotId = o["id"]?.jsonPrimitive?.contentOrNull ?: ""
        val cityName = o["city_name"]?.jsonPrimitive?.contentOrNull ?: "西安"
        val districtName = o["district_name"]?.jsonPrimitive?.contentOrNull ?: ""
        val name = o["name"]?.jsonPrimitive?.contentOrNull ?: "打卡地点"
        val shortName = o["short_name"]?.jsonPrimitive?.contentOrNull ?: name.take(8)
        val category = o["category"]?.jsonPrimitive?.contentOrNull ?: "打卡点"
        val addressHint = o["address_hint"]?.jsonPrimitive?.contentOrNull ?: ""
        val lat = o["lat"]?.jsonPrimitive?.doubleOrNull ?: 34.2122
        val lng = o["lng"]?.jsonPrimitive?.doubleOrNull ?: 108.9642
        val bgHex = o["card_bg_hex"]?.jsonPrimitive?.longOrNull ?: 0xFFFFECEAL
        val accentHex = o["card_accent_hex"]?.jsonPrimitive?.longOrNull ?: 0xFFE04843L
        val coverKey = o["cover_key"]?.jsonPrimitive?.contentOrNull ?: "spot_datang"
        val heatScore = o["heat_score"]?.jsonPrimitive?.doubleOrNull ?: 0.0

        val posts = o["posts"]?.jsonArray?.mapNotNull { el ->
            runCatching {
                val p = el.jsonObject
                val imgs = p["images"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }
                    ?.ifEmpty { listOf("res:$coverKey") } ?: listOf("res:$coverKey")
                val stops = p["ai_stops"]?.jsonArray?.mapNotNull { se ->
                    val so = se.jsonObject
                    val t = so["title"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    SampleStop(
                        dayIndex = so["day_index"]?.jsonPrimitive?.intOrNull ?: 1,
                        title = t,
                        eventType = EventType.fromName(so["event_type"]?.jsonPrimitive?.contentOrNull ?: "PLAY"),
                        lat = so["lat"]?.jsonPrimitive?.doubleOrNull ?: lat,
                        lng = so["lng"]?.jsonPrimitive?.doubleOrNull ?: lng,
                        startTime = so["start_time"]?.jsonPrimitive?.contentOrNull ?: "16:30",
                        note = so["note"]?.jsonPrimitive?.contentOrNull ?: ""
                    )
                } ?: emptyList()
                val comments = p["comments"]?.jsonArray?.mapNotNull { ce ->
                    val co = ce.jsonObject
                    PostComment(
                        id = co["id"]?.jsonPrimitive?.contentOrNull ?: "",
                        authorName = co["author_name"]?.jsonPrimitive?.contentOrNull ?: "旅友",
                        content = co["content"]?.jsonPrimitive?.contentOrNull ?: "",
                        timeText = co["time_text"]?.jsonPrimitive?.contentOrNull ?: "刚刚"
                    )
                } ?: emptyList()
                val pTitle = p["title"]?.jsonPrimitive?.contentOrNull ?: name
                PlazaMapPin(
                    id = p["id"]?.jsonPrimitive?.contentOrNull ?: "",
                    spotId = spotId,
                    tripTitle = pTitle,
                    shortTitle = shortName,
                    cityName = cityName,
                    districtName = districtName,
                    spotCategory = category,
                    addressHint = addressHint,
                    cardBgHex = bgHex,
                    cardAccentHex = accentHex,
                    coverDrawableName = imgs.first().removePrefix("res:"),
                    imageSources = imgs,
                    landmarkEmoji = "📍",
                    lat = lat,
                    lng = lng,
                    authorName = p["author_name"]?.jsonPrimitive?.contentOrNull ?: "旅友",
                    authorEmoji = "🧭",
                    teammateEmojis = listOf("🧭"),
                    styleTag = p["style_tag"]?.jsonPrimitive?.contentOrNull ?: category,
                    daysCount = 1,
                    highlightNote = p["body_text"]?.jsonPrimitive?.contentOrNull ?: "",
                    aiScanSummary = p["ai_scan_summary"]?.jsonPrimitive?.contentOrNull,
                    likeCount = p["like_count"]?.jsonPrimitive?.intOrNull ?: 0,
                    bookmarkCount = p["bookmark_count"]?.jsonPrimitive?.intOrNull ?: 0,
                    forkCount = 0,
                    comments = comments,
                    sampleStops = stops
                )
            }.getOrNull()
        } ?: emptyList()

        return SpotBucket(
            id = spotId,
            cityName = cityName,
            districtName = districtName,
            name = name,
            shortName = shortName,
            category = category,
            addressHint = addressHint,
            lat = lat,
            lng = lng,
            cardBgHex = bgHex,
            cardAccentHex = accentHex,
            coverKey = coverKey,
            heatScore = heatScore,
            posts = posts
        )
    }

    suspend fun fetchAllSpots(baseUrl: String): Result<List<SpotBucket>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${baseUrl.cleanUrl()}/api/v1/spots/all").get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                root["items"]?.jsonArray?.map { parseSpotBucket(it.jsonObject) } ?: emptyList()
            }
        }
    }

    suspend fun createSpotPostBackend(
        baseUrl: String,
        token: String,
        title: String,
        bodyText: String,
        images: List<String>,
        styleTag: String,
        cityName: String,
        districtName: String,
        spotName: String,
        lat: Double,
        lng: Double,
        cardBgHex: Long,
        cardAccentHex: Long
    ): Result<SpotBucket?> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("title", JsonPrimitive(title))
                put("body_text", JsonPrimitive(bodyText))
                put("images", buildJsonArray { images.forEach { add(JsonPrimitive(it)) } })
                put("style_tag", JsonPrimitive(styleTag))
                put("city_name", JsonPrimitive(cityName))
                put("district_name", JsonPrimitive(districtName))
                put("spot_name", JsonPrimitive(spotName))
                put("lat", JsonPrimitive(lat))
                put("lng", JsonPrimitive(lng))
                put("card_bg_hex", JsonPrimitive(cardBgHex))
                put("card_accent_hex", JsonPrimitive(cardAccentHex))
            }.toString()
            val req = Request.Builder()
                .url("${baseUrl.cleanUrl()}/api/v1/spots/posts")
                .addHeader("Authorization", "Bearer $token")
                .post(payload.toRequestBody(jsonMedia))
                .build()
            aiClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                root["spot"]?.jsonObject?.let { parseSpotBucket(it) }
            }
        }
    }

    suspend fun likePostBackend(baseUrl: String, token: String, postId: String) = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${baseUrl.cleanUrl()}/api/v1/spots/posts/$postId/like")
                .addHeader("Authorization", "Bearer $token")
                .post("{}".toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().close()
        }
    }

    suspend fun bookmarkPostBackend(baseUrl: String, token: String, postId: String) = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${baseUrl.cleanUrl()}/api/v1/spots/posts/$postId/bookmark")
                .addHeader("Authorization", "Bearer $token")
                .post("{}".toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().close()
        }
    }

    suspend fun commentPostBackend(baseUrl: String, token: String, postId: String, content: String) = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject { put("content", JsonPrimitive(content)) }.toString()
            val req = Request.Builder()
                .url("${baseUrl.cleanUrl()}/api/v1/spots/posts/$postId/comments")
                .addHeader("Authorization", "Bearer $token")
                .post(payload.toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().close()
        }
    }
}
