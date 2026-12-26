package com.wanderpop.app.data.model

import androidx.compose.ui.graphics.Color
import com.wanderpop.app.ui.theme.BerryPink
import com.wanderpop.app.ui.theme.LavenderSoft
import com.wanderpop.app.ui.theme.LemonPop
import com.wanderpop.app.ui.theme.MintCream
import com.wanderpop.app.ui.theme.PeachLight
import com.wanderpop.app.ui.theme.SkyMilk

enum class EventType(val label: String, val emoji: String, val badgeColor: Color) {
    PLAY("景点玩乐", "🎡", MintCream),
    RESTAURANT("美食探店", "🍜", PeachLight),
    HOTEL("酒店住宿", "🏨", LavenderSoft),
    CUSTOM_HOTEL("民宿/自订", "🏡", LavenderSoft),
    PLAIN("飞机航班", "✈️", SkyMilk),
    TRAIN("高铁/火车", "🚄", SkyMilk),
    BUS("大巴/公交", "🚌", LemonPop),
    SHIP("轮船/游船", "⛴️", SkyMilk),
    AUTOMOBILE("自驾/打车", "🚗", LemonPop),
    BICYCLE("骑行漫游", "🚲", MintCream),
    WALKING("CityWalk", "🚶", MintCream),
    TRANSPORT_OTHER("其他交通", "🧭", SkyMilk),
    LOCATION_OTHER("打卡地标", "📍", BerryPink),
    CUSTOM("自定义事项", "📝", LemonPop),
    UNKNOWN("待定", "✨", LemonPop);

    companion object {
        fun fromName(raw: String): EventType = entries.firstOrNull { it.name == raw } ?: PLAY
    }
}

enum class VoteType(val label: String, val emoji: String) {
    UP("必去", "😍"),
    MAYBE("都可以", "🤔"),
    DOWN("太远", "🙅")
}

data class UserProfileState(
    val userId: String = "usr_bear",
    val username: String = "bear",
    val nickname: String = "小熊漫游家",
    val bio: String = "喜欢慢节奏街区探索与手账记录",
    val homeCity: String = "西安",
    val avatarColorIndex: Int = 0,
    val avatarUri: String? = null,
    val tasteTags: List<String> = listOf("必逛街区", "宝藏小店", "美食小巷")
)

data class BackendUser(
    val id: String,
    val username: String,
    val nickname: String,
    val avatarEmoji: String = "🐻",
    val bio: String = "",
    val homeCity: String = "西安",
    val tasteTags: List<String> = emptyList(),
    val colorIndex: Int = 0,
    val footprints: List<FootprintCity> = emptyList()
)

data class UserPublicProfile(
    val user: BackendUser,
    val followerCount: Int = 0,
    val followingCount: Int = 0,
    val footprints: List<FootprintCity> = emptyList()
)

data class ChatRoomUiModel(
    val id: String,
    val roomType: String, // "DIRECT" or "GROUP"
    val name: String,
    val ownerId: String,
    val members: List<BackendUser>,
    val lastMessage: String,
    val lastSenderName: String,
    val lastTime: String,
    val unreadCount: Int = 0
)

data class ChatMessageUiModel(
    val id: String,
    val roomId: String,
    val senderId: String,
    val senderName: String,
    val msgType: String = "TEXT", // TEXT / SPOT_CARD / TRIP_CARD
    val content: String,
    val timeText: String
)

data class TripMember(
    val id: String,
    val name: String,
    val emoji: String,
    val avatarBgHex: Long,
    val role: String = "EDITOR",
    val isOnline: Boolean = true,
    val viewingDay: Int = 1
)

data class TripUiModel(
    val id: String,
    val title: String,
    val cityName: String,
    val coverEmoji: String,
    val daysCount: Int,
    val styleTag: String,
    val inviteCode: String,
    val isPublic: Boolean,
    val forkedFromAuthor: String?,
    val likeCount: Int,
    val isLiked: Boolean,
    val forkCount: Int,
    val members: List<TripMember>
)

data class TripEventUiModel(
    val id: String,
    val tripId: String,
    val dayIndex: Int,
    val orderIndex: Int,
    val eventType: EventType,
    val poiId: String,
    val title: String,
    val address: String,
    val lat: Double,
    val lng: Double,
    val startTime: String,
    val durationMin: Int,
    val note: String,
    val proposedBy: String
)

data class RouteSegmentInfo(
    val originPoiId: String,
    val destPoiId: String,
    val travelLabel: String,
    val distanceMeters: Int,
    val durationMinutes: Int,
    val fromCache: Boolean
)

data class CandidatePoiUiModel(
    val id: String,
    val tripId: String,
    val poiId: String,
    val name: String,
    val eventType: EventType,
    val lat: Double,
    val lng: Double,
    val proposedBy: String,
    val proposedEmoji: String,
    val reason: String,
    val upVotes: Int,
    val maybeVotes: Int,
    val downVotes: Int,
    val myVote: VoteType?,
    val scheduledDay: Int?
)

data class TripCommentUiModel(
    val id: String,
    val tripId: String,
    val targetEventId: String?,
    val authorName: String,
    val authorEmoji: String,
    val content: String,
    val timeText: String
)

data class ChecklistItemUiModel(
    val id: String,
    val tripId: String,
    val category: String,
    val title: String,
    val assigneeName: String,
    val assigneeEmoji: String,
    val isChecked: Boolean
)

data class TripExpenseUiModel(
    val id: String,
    val tripId: String,
    val title: String,
    val category: String,
    val amount: Double,
    val currency: String,
    val amountCny: Double,
    val payerName: String,
    val participants: List<String>
)

data class SettlementTransfer(
    val fromName: String,
    val toName: String,
    val amountCny: Double
)

data class PostComment(
    val id: String,
    val authorName: String,
    val content: String,
    val timeText: String
)

data class PlazaMapPin(
    val id: String,
    val spotId: String = "",
    val tripTitle: String,
    val shortTitle: String,
    val cityName: String,
    val districtName: String = "",
    val spotCategory: String = "打卡点",
    val addressHint: String = "",
    val cardBgHex: Long = 0xFFFFFFFF,
    val cardAccentHex: Long = 0xFFFF6B6B,
    val coverDrawableName: String,
    val imageSources: List<String> = emptyList(), // 1~9 张图片（支持 "res:spot_xxx" 或本地相册绝对路径）
    val landmarkEmoji: String,
    val lat: Double,
    val lng: Double,
    val authorName: String,
    val authorEmoji: String,
    val teammateEmojis: List<String>,
    val styleTag: String,
    val daysCount: Int,
    val highlightNote: String,
    val aiScanSummary: String? = null, // 非空表示 AI 扫描提取到了具体打卡推荐；为空表示纯文字分享
    val likeCount: Int,
    val bookmarkCount: Int = 86,
    val forkCount: Int,
    val isLiked: Boolean = false,
    val isBookmarked: Boolean = false,
    val comments: List<PostComment> = emptyList(),
    val sampleStops: List<SampleStop>
)

/**
 * 空间地点桶（1 个真实物理地点 <-> N 篇不同用户的帖子）：
 * 支撑全国城市聚合 / 商圈聚合 / 街区避让防重叠 / 同地多帖层叠卡片与抽屉翻看。
 */
data class SpotBucket(
    val id: String,
    val cityName: String,
    val districtName: String,
    val name: String,
    val shortName: String,
    val category: String,
    val addressHint: String,
    val lat: Double,
    val lng: Double,
    val cardBgHex: Long = 0xFFFFFFFF,
    val cardAccentHex: Long = 0xFFFF6B6B,
    val coverKey: String = "spot_datang",
    val heatScore: Double = 0.0,
    val posts: List<PlazaMapPin> = emptyList()
) {
    val postCount: Int get() = posts.size
    val topPost: PlazaMapPin? get() = posts.firstOrNull()
}

data class SampleStop(
    val dayIndex: Int,
    val title: String,
    val eventType: EventType,
    val lat: Double,
    val lng: Double,
    val startTime: String,
    val note: String
)

data class FootprintCity(
    val cityName: String,
    val emoji: String,
    val lat: Double,
    val lng: Double,
    val visitCount: Int,
    val friendsAlsoVisited: List<Pair<String, String>>
)

sealed interface AiCard {
    data class Thinking(val summary: String, val isExpanded: Boolean = false) : AiCard
    data class Markdown(val text: String) : AiCard
    data class Choices(val prompt: String, val options: List<String>) : AiCard
    data class PoiList(val messageId: String, val city: String, val pois: List<AiSuggestedPoi>) : AiCard
    data class JourneyPlan(
        val title: String,
        val city: String,
        val daysCount: Int,
        val styleTag: String,
        val stops: List<SampleStop>,
        val saved: Boolean = false
    ) : AiCard
}

data class AiSuggestedPoi(
    val poiId: String,
    val name: String,
    val eventType: EventType,
    val lat: Double,
    val lng: Double,
    val highlight: String,
    val isAdded: Boolean = false
)

data class AiChatMessage(
    val id: String,
    val isUser: Boolean,
    val userText: String = "",
    val cards: List<AiCard> = emptyList(),
    val isStreaming: Boolean = false
)

data class ApiSettings(
    val llmBaseUrl: String = "",
    val llmApiKey: String = "",
    val llmModel: String = "deepseek-chat",
    val amapKey: String = "",
    val backendBaseUrl: String = "http://127.0.0.1:8000"
)
