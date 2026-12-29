package com.wanderpop.app.ui.buddy

import android.content.Context
import android.util.Log
import com.wanderpop.app.BuildConfig
import com.wanderpop.app.R
import java.io.File
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody

@Serializable
data class AuthSession(
    val accessToken: String = "",
    val refreshToken: String = "",
    val expiresAtSec: Long = 0L,
    val userId: String = "",
    val email: String = "",
    val username: String = "",
) {
    val isValid: Boolean
        get() = accessToken.isNotBlank() && userId.isNotBlank()
}

@Serializable
private data class AuthEdgeRequest(
    val action: String,
    val account: String? = null,
    val username: String? = null,
    val password: String? = null,
    val nickname: String? = null,
    @SerialName("pet_name") val petName: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
)

@Serializable
private data class AuthEdgeResponse(
    @SerialName("access_token") val accessToken: String = "",
    @SerialName("refresh_token") val refreshToken: String = "",
    @SerialName("expires_in") val expiresIn: Long = 3600L,
    @SerialName("user_id") val userId: String = "",
    val email: String = "",
    val username: String = "",
    val nickname: String = "",
    @SerialName("pet_name") val petName: String = "",
    val error: String = "",
)

@Serializable
data class SupaUser(
    val id: String,
    val username: String = "",
    val nickname: String = "",
    @SerialName("pet_name") val petName: String = "青团",
    @SerialName("avatar_key") val avatarKey: String = "art_me",
    @SerialName("avatar_url") val avatarUrl: String = "",
    val bio: String = "",
    @SerialName("home_city") val homeCity: String = "西安",
    @SerialName("is_bot") val isBot: Boolean = false,
)

@Serializable
data class SupaPreferences(
    @SerialName("user_id") val userId: String,
    val prefs: Map<String, Float> = emptyMap(),
    val flags: Map<String, Boolean> = emptyMap(),
)

@Serializable
data class SupaMemory(
    val id: String,
    @SerialName("user_id") val userId: String,
    val content: String,
    val source: String = "manual",
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class LbsPoi(
    val id: String = "",
    val title: String = "",
    val address: String = "",
    val city: String = "",
    val district: String = "",
    val category: String = "",
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    @SerialName("distance_meters") val distanceMeters: Int? = null,
)

@Serializable
data class LbsGeoResult(
    val ok: Boolean = false,
    val city: String = "",
    val district: String = "",
    val address: String = "",
    val landmark: String = "",
    val lat: Double = 0.0,
    val lng: Double = 0.0,
)

@Serializable
data class LbsRouteLeg(
    @SerialName("distance_meters") val distanceMeters: Int = 0,
    @SerialName("duration_minutes") val durationMinutes: Int = 1,
    val mode: String = "walking",
    val summary: String = "",
    val polyline: List<List<Double>> = emptyList(),
    @SerialName("from_cache") val fromCache: Boolean = false,
)

@Serializable
data class LbsBatchRoute(
    val ok: Boolean = false,
    val mode: String = "walking",
    val legs: List<LbsRouteLeg> = emptyList(),
    @SerialName("total_distance_meters") val totalDistanceMeters: Int = 0,
    @SerialName("total_duration_minutes") val totalDurationMinutes: Int = 0,
    @SerialName("combined_polyline") val combinedPolyline: List<List<Double>> = emptyList(),
)

@Serializable
data class PlanStop(
    val name: String,
    val city: String = "西安",
    val address: String = "",
    val lat: Double = 34.2175,
    val lng: Double = 108.9665,
    @SerialName("cover_key") val coverKey: String = "art_xian",
    @SerialName("day_index") val dayIndex: Int = 0,
    @SerialName("start_time") val startTime: String = "",
    @SerialName("end_time") val endTime: String = "",
    @SerialName("duration_min") val durationMin: Int = 75,
    @SerialName("is_indoor") val isIndoor: Boolean = false,
    @SerialName("is_meal") val isMeal: Boolean = false,
    val tip: String = "",
    @SerialName("source_excerpt") val sourceExcerpt: String = "",
    @SerialName("leg_mode") val legMode: String = "",
    @SerialName("user_note") val userNote: String = "",
    @SerialName("cost_cny") val costCny: Int = 0,
    @SerialName("booked") val booked: Boolean = false,
    @SerialName("stop_kind") val stopKind: String = "",
    @SerialName("trip_settings") val tripSettings: TripSettings? = null,
)

@Serializable
data class PlannerStopDto(
    val name: String,
    val city: String = "西安",
    val address: String = "",
    val lat: Double = 34.219,
    val lng: Double = 108.964,
    @SerialName("cover_key") val coverKey: String = "art_xian",
    @SerialName("start_time") val startTime: String = "",
    @SerialName("end_time") val endTime: String = "",
    @SerialName("duration_min") val durationMin: Int = 75,
    @SerialName("is_indoor") val isIndoor: Boolean? = null,
    @SerialName("is_meal") val isMeal: Boolean? = null,
    val intensity: Int = 1,
    @SerialName("queue_min") val queueMin: Int = 10,
    val tip: String = "",
    @SerialName("source_excerpt") val sourceExcerpt: String = "",
)

@Serializable
data class IntercityTransferDto(
    @SerialName("from_city") val fromCity: String = "",
    @SerialName("to_city") val toCity: String = "",
    @SerialName("mode_label") val modeLabel: String = "城际高铁/快线",
    @SerialName("distance_km") val distanceKm: Int = 0,
    @SerialName("duration_min") val durationMin: Int = 45,
)

@Serializable
data class ObjectiveBreakdownDto(
    @SerialName("total_travel_min") val totalTravelMin: Int = 0,
    @SerialName("estimated_steps_per_day") val estimatedStepsPerDay: Int = 0,
    @SerialName("estimated_cost_per_day_cny") val estimatedCostPerDayCny: Int = 0,
    @SerialName("indoor_ratio_pct") val indoorRatioPct: Int = 0,
    @SerialName("meal_days_covered") val mealDaysCovered: String = "",
    @SerialName("closed_risks_checked") val closedRisksChecked: Int = 0,
    @SerialName("budget_status") val budgetStatus: String = "",
)

@Serializable
data class PlannerDayDto(
    val day: Int,
    val weekday: Int = 0,
    @SerialName("weekday_label") val weekdayLabel: String = "",
    @SerialName("travel_min") val travelMin: Int = 0,
    @SerialName("hotel_name") val hotelName: String = "",
    @SerialName("intercity_transfer") val intercityTransfer: IntercityTransferDto? = null,
    val stops: List<PlannerStopDto> = emptyList(),
)

@Serializable
data class PlannerIssue(
    val day: Int = 1,
    @SerialName("stop_name") val stopName: String = "",
    val severity: String = "WARN",
    val code: String = "",
    val title: String = "",
    val detail: String = "",
    val suggestion: String = "",
)

@Serializable
data class PlannerAudit(
    val score: Int = 100,
    val grade: String = "优秀",
    @SerialName("hard_count") val hardCount: Int = 0,
    @SerialName("warn_count") val warnCount: Int = 0,
    val summary: String = "",
    val issues: List<PlannerIssue> = emptyList(),
)

@Serializable
data class PlannerTimeShift(
    val name: String = "",
    val from: String = "",
    val to: String = "",
)

@Serializable
data class PlannerDiff(
    @SerialName("locked_days") val lockedDays: List<Int> = emptyList(),
    @SerialName("changed_day") val changedDay: Int = 1,
    @SerialName("unaffected_days_preserved") val unaffectedDaysPreserved: Boolean = true,
    val removed: List<String> = emptyList(),
    val added: List<String> = emptyList(),
    @SerialName("time_shifted") val timeShifted: List<PlannerTimeShift> = emptyList(),
    val summary: String = "",
)

@Serializable
data class PlannerGenerateResp(
    val ok: Boolean = false,
    val solver: String = "",
    @SerialName("elapsed_ms") val elapsedMs: Int = 0,
    val score: Int = 100,
    @SerialName("applied_flags") val appliedFlags: List<String> = emptyList(),
    @SerialName("travel_mode") val travelMode: String = "walking",
    @SerialName("days_plan") val daysPlan: List<PlannerDayDto> = emptyList(),
    @SerialName("unscheduled_stops") val unscheduledStops: List<PlannerStopDto> = emptyList(),
    @SerialName("objective_breakdown") val objectiveBreakdown: ObjectiveBreakdownDto? = null,
    @SerialName("verified_sources") val verifiedSources: List<String> = emptyList(),
    val audit: PlannerAudit? = null,
    val error: String = "",
)

@Serializable
data class PlannerAuditResp(
    val ok: Boolean = false,
    @SerialName("elapsed_ms") val elapsedMs: Int = 0,
    val score: Int = 100,
    val grade: String = "优秀",
    @SerialName("hard_count") val hardCount: Int = 0,
    @SerialName("warn_count") val warnCount: Int = 0,
    val summary: String = "",
    val issues: List<PlannerIssue> = emptyList(),
    val error: String = "",
)

@Serializable
data class PlannerRepairResp(
    val ok: Boolean = false,
    val scenario: String = "",
    @SerialName("elapsed_ms") val elapsedMs: Int = 0,
    @SerialName("days_plan") val daysPlan: List<PlannerDayDto> = emptyList(),
    val diff: PlannerDiff? = null,
    val audit: PlannerAudit? = null,
    val error: String = "",
)

@Serializable
private data class PlannerGenerateReq(
    val action: String = "generate",
    @SerialName("start_weekday") val startWeekday: Int?,
    val city: String,
    val days: Int,
    @SerialName("candidate_stops") val candidateStops: List<PlannerStopDto>,
    val flags: Map<String, Boolean>,
    @SerialName("travel_mode") val travelMode: String,
    @SerialName("auto_fill") val autoFill: Boolean = true,
    @SerialName("ensure_meals") val ensureMeals: Boolean = false,
    @SerialName("allow_multi_city") val allowMultiCity: Boolean = false,
    @SerialName("hotel_anchor") val hotelAnchor: PlannerStopDto? = null,
    @SerialName("day_hotels") val dayHotels: Map<String, PlannerStopDto> = emptyMap(),
    @SerialName("first_day_start") val firstDayStart: String? = null,
    @SerialName("last_day_end") val lastDayEnd: String? = null,
    @SerialName("daily_budget_cny") val dailyBudgetCny: Int = 0,
    @SerialName("companion_type") val companionType: String = "solo",
    val stream: Boolean = false,
)

@Serializable
data class SseStepPayload(
    val step: Int = 0,
    val text: String = "",
)

@Serializable
private data class PlannerAuditReq(
    val action: String = "audit",
    @SerialName("days_plan") val daysPlan: List<PlannerDayDto>,
    val flags: Map<String, Boolean>,
    @SerialName("travel_mode") val travelMode: String,
)

@Serializable
private data class PlannerRepairReq(
    val action: String = "repair",
    @SerialName("days_plan") val daysPlan: List<PlannerDayDto>,
    @SerialName("target_day") val targetDay: Int,
    val scenario: String,
    @SerialName("target_stop_name") val targetStopName: String? = null,
    @SerialName("new_stop") val newStop: PlannerStopDto? = null,
    @SerialName("rain_window") val rainWindow: String = "14:00-18:00",
    @SerialName("delay_minutes") val delayMinutes: Int = 90,
    val flags: Map<String, Boolean>,
    @SerialName("travel_mode") val travelMode: String,
)

@Serializable
data class AiChatResp(
    val ok: Boolean = false,
    val model: String = "deepseek-chat",
    @SerialName("elapsed_ms") val elapsedMs: Int = 0,
    val reply: String = "",
    @SerialName("place_ref") val placeRef: String? = null,
    val message: SupaMessage? = null,
    val error: String = "",
)

@Serializable
private data class AiChatReq(
    val action: String = "chat",
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("user_text") val userText: String,
    val stream: Boolean = true,
    @SerialName("active_plan_id") val activePlanId: String = "",
    @SerialName("web_search") val webSearch: Boolean = true,
    @SerialName("web_context") val webContext: String = "",
    @SerialName("city_hint") val cityHint: String = "",
    @SerialName("plan_snapshot") val planSnapshot: String = "",
    @SerialName("user_lat") val userLat: Double? = null,
    @SerialName("user_lng") val userLng: Double? = null,
)

@Serializable
private data class EnsureCompanionReq(val action: String = "ensure_companion")

@Serializable
private data class EnsureCompanionResp(
    val ok: Boolean = false,
    val error: String = "",
    val conversation: SupaConversation? = null,
)

@Serializable
private data class AiStreamDelta(
    val delta: String = "",
)

@Serializable
private data class AiStreamDone(
    val ok: Boolean = false,
    val model: String = "deepseek-chat",
    @SerialName("elapsed_ms") val elapsedMs: Int = 0,
    val message: SupaMessage? = null,
    val error: String = "",
)

@Serializable
private data class AiGuideParseReq(
    val action: String = "parse_guide",
    val text: String,
    @SerialName("city_hint") val cityHint: String = "",
)

@Serializable
data class AiGuideParseResp(
    val ok: Boolean = false,
    val model: String = "deepseek-chat",
    @SerialName("elapsed_ms") val elapsedMs: Int = 0,
    @SerialName("detected_city") val detectedCity: String = "西安",
    @SerialName("suggested_title") val suggestedTitle: String = "",
    @SerialName("suggested_days") val suggestedDays: Int = 1,
    val summary: String = "",
    @SerialName("ai_warnings") val aiWarnings: List<String> = emptyList(),
    @SerialName("crawled_url") val crawledUrl: String = "",
    @SerialName("crawled_title") val crawledTitle: String = "",
    @SerialName("crawl_note") val crawlNote: String = "",
    @SerialName("days_plan") val daysPlan: List<PlannerDayDto> = emptyList(),
    val stops: List<PlanStop> = emptyList(),
    val error: String = "",
)

@Serializable
data class NlHistoryMsg(
    val role: String,
    val content: String,
)

@Serializable
private data class AiNlDraftReq(
    val action: String = "nl_draft",
    val prompt: String,
    @SerialName("city_hint") val cityHint: String = "",
    val answers: Map<String, String> = emptyMap(),
    val history: List<NlHistoryMsg> = emptyList(),
    val stream: Boolean = false,
)

@Serializable
data class AiClarification(
    val id: String = "",
    val question: String = "",
    val options: List<String> = emptyList(),
    @SerialName("default_index") val defaultIndex: Int = 0,
)

@Serializable
data class AiNlDraftResp(
    val ok: Boolean = false,
    val model: String = "deepseek-chat",
    @SerialName("elapsed_ms") val elapsedMs: Int = 0,
    val city: String = "西安",
    val days: Int = 2,
    val pace: Int = 1,
    val mode: String = "transit",
    val theme: String = "不限",
    @SerialName("companion_type") val companionType: String = "solo",
    @SerialName("daily_budget_cny") val dailyBudgetCny: Int = 0,
    @SerialName("late_start") val lateStart: Boolean = false,
    @SerialName("avoid_queues") val avoidQueues: Boolean = false,
    @SerialName("arrival_slot") val arrivalSlot: String = "morning",
    @SerialName("departure_slot") val departureSlot: String = "evening",
    @SerialName("arrival_time") val arrivalTime: String = "",
    @SerialName("departure_time") val departureTime: String = "",
    @SerialName("allow_multi_city") val allowMultiCity: Boolean = false,
    @SerialName("hotel_anchor") val hotelAnchor: PlanStop? = null,
    @SerialName("suggested_title") val suggestedTitle: String = "",
    val summary: String = "",
    @SerialName("reasoning_steps") val reasoningSteps: List<String> = emptyList(),
    val clarifications: List<AiClarification> = emptyList(),
    val stops: List<PlanStop> = emptyList(),
    val error: String = "",
)

@Serializable
private data class AiBookingParseReq(
    val action: String = "parse_booking",
    val text: String,
    @SerialName("city_hint") val cityHint: String = "",
)

@Serializable
data class AiBookingParseResp(
    val ok: Boolean = false,
    @SerialName("booking_type") val bookingType: String = "mixed",
    val city: String = "",
    @SerialName("departure_date") val departureDate: String = "",
    @SerialName("return_date") val returnDate: String = "",
    @SerialName("arrival_time") val arrivalTime: String = "",
    @SerialName("departure_time") val departureTime: String = "",
    @SerialName("hotel_name") val hotelName: String = "",
    @SerialName("station_name") val stationName: String = "",
    @SerialName("hotel_anchor") val hotelAnchor: PlanStop? = null,
    val summary: String = "",
    val error: String = "",
)

@Serializable
private data class AiVisitGenReq(
    val action: String = "visit_generate",
    val intent: String,
    @SerialName("plan_id") val planId: String? = null,
    val stream: Boolean = false,
)

@Serializable
data class VisitMatchPreview(
    @SerialName("target_pet_name") val targetPetName: String = "",
    @SerialName("target_nickname") val targetNickname: String = "",
    @SerialName("avatar_slot") val avatarSlot: Int = 0,
    @SerialName("spot_place") val spotPlace: String = "",
    val returning: Boolean = false,
)

@Serializable
private data class VisitStreamTurn(
    val round: String = "",
    val visitor: String = "",
    val host: String = "",
    val vibe: String = "",
)

@Serializable
data class AiVisitGenResp(
    val ok: Boolean = false,
    val model: String = "deepseek-chat",
    @SerialName("elapsed_ms") val elapsedMs: Int = 0,
    val card: SupaVisitCard? = null,
    val error: String = "",
)

@Serializable
private data class AiExtractMemoriesReq(
    val action: String = "extract_memories",
)

@Serializable
data class AiExtractMemoriesResp(
    val ok: Boolean = false,
    val model: String = "deepseek-chat",
    @SerialName("elapsed_ms") val elapsedMs: Int = 0,
    @SerialName("added_memories") val addedMemories: List<SupaMemory> = emptyList(),
    val summary: String = "",
    val error: String = "",
)

@Serializable
private data class LbsPoiSearchRequest(
    val action: String = "poi_search",
    val keyword: String,
    val city: String = "",
    @SerialName("strict_city") val strictCity: Boolean = true,
    val lat: Double? = null,
    val lng: Double? = null,
)

@Serializable
private data class LbsCityHotSpotsRequest(
    val action: String = "city_hot_spots",
    val city: String,
    val category: String = "all",
    val limit: Int = 12,
    val lat: Double? = null,
    val lng: Double? = null,
)

@Serializable
private data class LbsPoiSearchResponse(
    val ok: Boolean = false,
    val items: List<LbsPoi> = emptyList(),
    val error: String = "",
)

@Serializable
private data class LbsReverseGeoRequest(
    val action: String = "reverse_geocode",
    val lat: Double,
    val lng: Double,
)

@Serializable
private data class LbsStopCoord(
    val lat: Double,
    val lng: Double,
    val name: String = "",
    @SerialName("leg_mode") val legMode: String = "",
)

@Serializable
private data class LbsBatchRouteRequest(
    val action: String = "batch_route",
    val mode: String,
    val stops: List<LbsStopCoord>,
)

@Serializable
private data class LbsSingleRouteRequest(
    val action: String = "route",
    val mode: String,
    @SerialName("origin_lat") val originLat: Double,
    @SerialName("origin_lng") val originLng: Double,
    @SerialName("dest_lat") val destLat: Double,
    @SerialName("dest_lng") val destLng: Double,
)

@Serializable
data class SupaPost(
    val id: String,
    @SerialName("author_id") val authorId: String,
    @SerialName("author_name") val authorName: String,
    val title: String,
    val place: String,
    val city: String,
    val tag: String = "小众冷门",
    val body: String = "",
    val address: String = "",
    val district: String = "",
    @SerialName("cover_key") val coverKey: String = "art_coast",
    val photos: List<String> = emptyList(),
    val lat: Double = 34.2175,
    val lng: Double = 108.9665,
    @SerialName("is_public") val isPublic: Boolean = true,
    @SerialName("like_count") val likeCount: Int = 0,
    @SerialName("bookmark_count") val bookmarkCount: Int = 0,
    @SerialName("comment_count") val commentCount: Int = 0,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class SupaComment(
    val id: String,
    @SerialName("post_id") val postId: String,
    @SerialName("author_id") val authorId: String,
    @SerialName("author_name") val authorName: String,
    @SerialName("author_avatar_key") val authorAvatarKey: String = "art_me",
    @SerialName("author_avatar_url") val authorAvatarUrl: String = "",
    val content: String,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class SupaFollow(
    @SerialName("follower_id") val followerId: String,
    @SerialName("followee_id") val followeeId: String,
)

@Serializable
data class SupaGroupMember(
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("user_id") val userId: String,
    val role: String = "member",
)

@Serializable
private data class CommentInsertPayload(
    val id: String,
    @SerialName("post_id") val postId: String,
    @SerialName("author_id") val authorId: String,
    @SerialName("author_name") val authorName: String,
    @SerialName("author_avatar_key") val authorAvatarKey: String,
    @SerialName("author_avatar_url") val authorAvatarUrl: String,
    val content: String,
)

@Serializable
private data class SocialSendMsgReq(
    val action: String = "send_message",
    val id: String,
    @SerialName("conversation_id") val conversationId: String,
    val content: String,
    @SerialName("place_ref") val placeRef: String? = null,
    @SerialName("plan_ref") val planRef: String? = null,
    @SerialName("audio_url") val audioUrl: String = "",
)

@Serializable
private data class SocialCreateGroupReq(
    val action: String = "create_group",
    val name: String,
    @SerialName("member_user_ids") val memberUserIds: List<String>,
    val topic: String = "",
)

@Serializable
private data class SocialAddMembersReq(
    val action: String = "add_group_members",
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("member_user_ids") val memberUserIds: List<String>,
)

@Serializable
private data class SocialRenameGroupReq(
    val action: String = "rename_group",
    @SerialName("conversation_id") val conversationId: String,
    val name: String,
)

@Serializable
private data class SocialStartDirectReq(
    val action: String = "start_direct",
    @SerialName("peer_user_id") val peerUserId: String,
)

@Serializable
private data class SocialConvResp(
    val ok: Boolean = false,
    val conversation: SupaConversation? = null,
    val error: String = "",
)

@Serializable
data class VisitDimension(val label: String, val points: Int, val max: Int, val detail: String)

@Serializable
data class VisitRound(val round: String, val visitor: String, val host: String)

@Serializable
data class Icebreaker(
    @SerialName("common_points") val commonPoints: List<String> = emptyList(),
    @SerialName("suggested_place") val suggestedPlace: String = "",
    @SerialName("place_ref") val placeRef: String? = null,
    val openers: List<String> = emptyList(),
)

@Serializable
private data class SocialVisitReq(
    val action: String,
    @SerialName("card_id") val cardId: String? = null,
    @SerialName("conversation_id") val conversationId: String? = null,
)

@Serializable
private data class IncomingVisitsResp(val cards: List<SupaVisitCard> = emptyList())

@Serializable
data class SupaVisitCard(
    val id: String,
    @SerialName("owner_user_id") val ownerUserId: String,
    @SerialName("target_user_id") val targetUserId: String,
    @SerialName("target_nickname") val targetNickname: String,
    @SerialName("target_pet_name") val targetPetName: String,
    @SerialName("avatar_slot") val avatarSlot: Int = 0,
    @SerialName("match_score") val matchScore: Int = 90,
    @SerialName("match_badge") val matchBadge: String = "契合度 90%",
    @SerialName("distance_label") val distanceLabel: String = "同城约 2.5 km",
    val tags: List<String> = emptyList(),
    @SerialName("pet_opening") val petOpening: String = "",
    @SerialName("target_reply") val targetReply: String = "",
    val topic: String = "",
    @SerialName("spot_place") val spotPlace: String = "",
    @SerialName("spot_cover_key") val spotCoverKey: String = "art_xian",
    val status: String = "pending",
    @SerialName("match_dimensions") val matchDimensions: List<VisitDimension> = emptyList(),
    val dialogue: List<VisitRound> = emptyList(),
    val recommendation: String = "",
    val intent: String = "",
    @SerialName("bound_plan_id") val boundPlanId: String? = null,
    @SerialName("visitor_nickname") val visitorNickname: String = "",
    @SerialName("visitor_pet_name") val visitorPetName: String = "",
    @SerialName("target_avatar_url") val targetAvatarUrl: String = "",
    @SerialName("spot_post_id") val spotPostId: String? = null,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class SupaConversation(
    val id: String,
    val kind: String,
    @SerialName("owner_user_id") val ownerUserId: String,
    @SerialName("peer_user_id") val peerUserId: String? = null,
    val title: String,
    val subtitle: String = "",
    @SerialName("avatar_key") val avatarKey: String = "buddy",
    @SerialName("avatar_slot") val avatarSlot: Int = -1,
    val topic: String = "",
    @SerialName("unread_count") val unreadCount: Int = 0,
    @SerialName("last_message_preview") val lastMessagePreview: String = "",
    @SerialName("last_message_at") val lastMessageAt: String = "",
    val icebreaker: Icebreaker? = null,
)

@Serializable
data class SupaMessage(
    val id: String,
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("sender_id") val senderId: String,
    @SerialName("sender_name") val senderName: String,
    @SerialName("is_mine") val isMine: Boolean = false,
    val content: String,
    @SerialName("place_ref") val placeRef: String? = null,
    @SerialName("plan_ref") val planRef: String? = null,
    @SerialName("audio_url") val audioUrl: String = "",
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class SupaPlan(
    val id: String,
    @SerialName("owner_user_id") val ownerUserId: String,
    val title: String,
    val city: String = "西安",
    val dates: String = "",
    val status: String = "待出发",
    val days: Int = 1,
    @SerialName("stop_places") val stopPlaces: List<String> = emptyList(),
    @SerialName("stops_detail") val stopsDetail: List<PlanStop> = emptyList(),
    @SerialName("cover_key") val coverKey: String = "xian_sunset",
)

@Serializable
data class SupaInteraction(
    @SerialName("user_id") val userId: String,
    @SerialName("post_id") val postId: String,
    val kind: String,
)

@Serializable
data class SupaMemo(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("time_label") val timeLabel: String,
    val content: String,
    @SerialName("audio_url") val audioUrl: String = "",
    val synced: Boolean = true,
    val typed: Boolean = true,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
private data class MessageInsertPayload(
    val id: String,
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("sender_id") val senderId: String,
    @SerialName("sender_name") val senderName: String,
    @SerialName("is_mine") val isMine: Boolean,
    val content: String,
    @SerialName("place_ref") val placeRef: String? = null,
    @SerialName("plan_ref") val planRef: String? = null,
    @SerialName("audio_url") val audioUrl: String = "",
)

@Serializable
private data class ConversationUpsertPayload(
    val id: String,
    val kind: String,
    @SerialName("owner_user_id") val ownerUserId: String,
    @SerialName("peer_user_id") val peerUserId: String?,
    val title: String,
    val subtitle: String,
    @SerialName("avatar_key") val avatarKey: String,
    @SerialName("avatar_slot") val avatarSlot: Int,
    val topic: String,
    @SerialName("unread_count") val unreadCount: Int,
    @SerialName("last_message_preview") val lastMessagePreview: String,
)

@Serializable
private data class PostUpsertPayload(
    val id: String,
    @SerialName("author_id") val authorId: String,
    @SerialName("author_name") val authorName: String,
    val title: String,
    val place: String,
    val city: String,
    val tag: String,
    val body: String,
    val address: String,
    val district: String,
    @SerialName("cover_key") val coverKey: String,
    val photos: List<String>,
    val lat: Double,
    val lng: Double,
    @SerialName("is_public") val isPublic: Boolean,
    @SerialName("like_count") val likeCount: Int,
)

@Serializable
private data class MemoUpsertPayload(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("time_label") val timeLabel: String,
    val content: String,
    @SerialName("audio_url") val audioUrl: String,
    val synced: Boolean,
    val typed: Boolean,
)

@Serializable
private data class MemoryUpsertPayload(
    val id: String,
    @SerialName("user_id") val userId: String,
    val content: String,
    val source: String,
)

@Serializable
private data class ProfilePatchPayload(
    val nickname: String,
    val bio: String,
    @SerialName("pet_name") val petName: String,
    @SerialName("avatar_url") val avatarUrl: String,
)

data class CloudSnapshot(
    val me: SupaUser?,
    val users: List<SupaUser>,
    val preferences: SupaPreferences?,
    val memories: List<SupaMemory>,
    val posts: List<SupaPost>,
    val visitCards: List<SupaVisitCard>,
    val conversations: List<SupaConversation>,
    val messages: List<SupaMessage>,
    val plans: List<SupaPlan>,
    val interactions: List<SupaInteraction>,
    val memos: List<SupaMemo>,
    val follows: List<SupaFollow>,
    val groupMembers: List<SupaGroupMember>,
)

fun drawableForKey(key: String): Int =
    when (key) {
        "art_xian" -> R.drawable.art_xian
        "art_cafe" -> R.drawable.art_cafe
        "art_dali" -> R.drawable.art_dali
        "art_coast" -> R.drawable.art_coast
        "art_me" -> R.drawable.art_me
        "xian_sunset" -> R.drawable.xian_sunset
        "spot_datang" -> R.drawable.spot_datang
        "spot_rooftop" -> R.drawable.spot_rooftop
        "spot_roujiamo" -> R.drawable.spot_roujiamo
        "spot_changan12" -> R.drawable.spot_changan12
        "spot_furong" -> R.drawable.spot_furong
        "cover_chengdu" -> R.drawable.cover_chengdu
        "cover_wanning" -> R.drawable.cover_wanning
        "cover_altay" -> R.drawable.cover_altay
        "buddy" -> R.drawable.buddy
        else -> R.drawable.art_coast
    }

fun keyForDrawable(res: Int): String =
    when (res) {
        R.drawable.art_xian -> "art_xian"
        R.drawable.art_cafe -> "art_cafe"
        R.drawable.art_dali -> "art_dali"
        R.drawable.art_coast -> "art_coast"
        R.drawable.art_me -> "art_me"
        R.drawable.xian_sunset -> "xian_sunset"
        R.drawable.spot_datang -> "spot_datang"
        R.drawable.spot_rooftop -> "spot_rooftop"
        R.drawable.spot_roujiamo -> "spot_roujiamo"
        R.drawable.spot_changan12 -> "spot_changan12"
        R.drawable.spot_furong -> "spot_furong"
        R.drawable.cover_chengdu -> "cover_chengdu"
        R.drawable.cover_wanning -> "cover_wanning"
        R.drawable.cover_altay -> "cover_altay"
        else -> "art_coast"
    }

fun formatIsoTime(iso: String): String {
    if (iso.isBlank()) return ""
    val normalized =
        iso.trim()
            .replace(' ', 'T')
            .replace(Regex("""([+-]\d{2})$"""), "$1:00")
            .replace(Regex("""([+-]\d{2})(\d{2})$"""), "$1:$2")
    val instant =
        runCatching { java.time.OffsetDateTime.parse(normalized).toInstant() }.getOrNull()
            ?: runCatching { java.time.Instant.parse(normalized) }.getOrNull()
            ?: runCatching {
                java.time.LocalDateTime.parse(normalized.substringBefore(".").take(19))
                    .atZone(java.time.ZoneOffset.UTC)
                    .toInstant()
            }.getOrNull()
            ?: return iso.take(16).takeLast(5)
    val diffMs = System.currentTimeMillis() - instant.toEpochMilli()
    val localZdt = instant.atZone(java.time.ZoneId.systemDefault())
    val nowZdt = java.time.ZonedDateTime.now(java.time.ZoneId.systemDefault())
    return when {
        diffMs in -60_000L..60_000L -> "刚刚"
        localZdt.toLocalDate() == nowZdt.toLocalDate() ->
            "%02d:%02d".format(localZdt.hour, localZdt.minute)
        localZdt.toLocalDate() == nowZdt.toLocalDate().minusDays(1) -> "昨天"
        else -> "%02d.%02d".format(localZdt.monthValue, localZdt.dayOfMonth)
    }
}

object SupabaseStore {
    private const val TAG = "SupabaseStore"
    private const val PREF_AUTH = "buddy_auth_session"
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }
    val httpClient: OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .build()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    var session: AuthSession = AuthSession()
        private set

    fun init(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        val prefs = context.applicationContext.getSharedPreferences(PREF_AUTH, Context.MODE_PRIVATE)
        val raw = prefs.getString("session", "") ?: ""
        if (raw.isNotBlank()) {
            session = runCatching { json.decodeFromString<AuthSession>(raw) }.getOrDefault(AuthSession())
        }
    }

    private fun persistSession(next: AuthSession) {
        session = next
        appContext?.getSharedPreferences(PREF_AUTH, Context.MODE_PRIVATE)
            ?.edit()
            ?.putString("session", if (next.isValid) json.encodeToString(next) else "")
            ?.apply()
    }

    val currentUserId: String
        get() = session.userId

    val isAuthenticated: Boolean
        get() = session.isValid

    val isConfigured: Boolean
        get() =
            BuildConfig.SUPABASE_URL.isNotBlank() &&
                BuildConfig.SUPABASE_PUBLISHABLE_KEY.isNotBlank()

    private fun restUrl(path: String): String = "${BuildConfig.SUPABASE_URL}/rest/v1/$path"

    private fun funcUrl(name: String): String = "${BuildConfig.SUPABASE_URL}/functions/v1/$name"

    private fun storageUploadUrl(bucket: String, objectPath: String): String =
        "${BuildConfig.SUPABASE_URL}/storage/v1/object/$bucket/$objectPath"

    private fun storagePublicUrl(bucket: String, objectPath: String): String =
        "${BuildConfig.SUPABASE_URL}/storage/v1/object/public/$bucket/$objectPath"

    private fun enc(v: String): String = URLEncoder.encode(v, "UTF-8")

    private suspend fun ensureFreshToken(): Boolean {
        val cur = session
        if (!cur.isValid) return false
        val nowSec = System.currentTimeMillis() / 1000L
        if (cur.expiresAtSec > nowSec + 90L) return true
        if (cur.refreshToken.isBlank()) return true
        return refreshSession().isSuccess
    }

    private fun baseRequest(path: String): Request.Builder {
        val b =
            Request.Builder()
                .url(restUrl(path))
                .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                .header("Accept", "application/json")
        if (session.accessToken.isNotBlank()) {
            b.header("Authorization", "Bearer ${session.accessToken}")
        }
        return b
    }

    suspend fun login(account: String, password: String): Result<AuthSession> =
        callAuthEdge(AuthEdgeRequest(action = "login", account = account, password = password))

    suspend fun register(
        username: String,
        password: String,
        nickname: String,
        petName: String,
    ): Result<AuthSession> =
        callAuthEdge(
            AuthEdgeRequest(
                action = "register",
                username = username,
                password = password,
                nickname = nickname,
                petName = petName,
            )
        )

    suspend fun refreshSession(): Result<AuthSession> {
        val rt = session.refreshToken
        if (rt.isBlank()) return Result.failure(IllegalStateException("无刷新令牌"))
        return callAuthEdge(AuthEdgeRequest(action = "refresh", refreshToken = rt))
    }

    fun logout() {
        persistSession(AuthSession())
    }

    private suspend fun callAuthEdge(payload: AuthEdgeRequest): Result<AuthSession> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!isConfigured) error("Supabase 尚未配置")
                val req =
                    Request.Builder()
                        .url(funcUrl("buddy-auth"))
                        .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                        .header("Content-Type", "application/json")
                        .post(json.encodeToString(payload).toRequestBody(jsonMedia))
                        .build()
                httpClient.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    val parsed = runCatching { json.decodeFromString<AuthEdgeResponse>(raw) }.getOrNull()
                    if (!resp.isSuccessful || parsed == null || parsed.accessToken.isBlank()) {
                        val msg = parsed?.error?.takeIf { it.isNotBlank() } ?: "认证失败 (HTTP ${resp.code})"
                        error(msg)
                    }
                    val next =
                        AuthSession(
                            accessToken = parsed.accessToken,
                            refreshToken = parsed.refreshToken,
                            expiresAtSec = (System.currentTimeMillis() / 1000L) + parsed.expiresIn,
                            userId = parsed.userId,
                            email = parsed.email,
                            username = parsed.username.ifBlank { session.username },
                        )
                    persistSession(next)
                    next
                }
            }
        }

    suspend fun checkBackendHealth(): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = BuildConfig.BACKEND_BASE_URL
                if (base.isBlank()) error("未配置后端地址")
                val req = Request.Builder().url("$base/health").get().build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    resp.body?.string().orEmpty()
                }
            }
        }

    private suspend inline fun <reified T> getList(path: String): List<T> =
        withContext(Dispatchers.IO) {
            if (!isConfigured) return@withContext emptyList()
            ensureFreshToken()
            var resp = httpClient.newCall(baseRequest(path).get().build()).execute()
            if (resp.code == 401 && session.refreshToken.isNotBlank()) {
                resp.close()
                if (refreshSession().isSuccess) {
                    resp = httpClient.newCall(baseRequest(path).get().build()).execute()
                } else {
                    error("登录已过期，请重新登录")
                }
            }
            resp.use { r ->
                val body = r.body?.string().orEmpty()
                if (!r.isSuccessful) {
                    error("GET $path failed: HTTP ${r.code} $body")
                }
                if (body.isBlank()) emptyList() else json.decodeFromString(body)
            }
        }

    private suspend fun executeWithAuthRetry(buildReq: () -> Request): okhttp3.Response {
        var resp = httpClient.newCall(buildReq()).execute()
        if (resp.code == 401 && session.refreshToken.isNotBlank()) {
            resp.close()
            if (refreshSession().isSuccess) {
                resp = httpClient.newCall(buildReq()).execute()
            }
        }
        return resp
    }

    private suspend fun postJson(
        path: String,
        payload: String,
        prefer: String = "return=minimal",
    ): Boolean =
        withContext(Dispatchers.IO) {
            if (!isConfigured || !isAuthenticated) return@withContext false
            ensureFreshToken()
            executeWithAuthRetry {
                baseRequest(path)
                    .header("Prefer", prefer)
                    .post(payload.toRequestBody(jsonMedia))
                    .build()
            }.use { resp ->
                if (!resp.isSuccessful) {
                    Log.e(TAG, "POST $path HTTP ${resp.code}: ${resp.body?.string()}")
                    false
                } else {
                    true
                }
            }
        }

    private suspend fun patchJson(path: String, payload: String): Boolean =
        withContext(Dispatchers.IO) {
            if (!isConfigured || !isAuthenticated) return@withContext false
            ensureFreshToken()
            executeWithAuthRetry {
                baseRequest(path)
                    .header("Prefer", "return=minimal")
                    .patch(payload.toRequestBody(jsonMedia))
                    .build()
            }.use { resp ->
                if (!resp.isSuccessful) {
                    Log.e(TAG, "PATCH $path HTTP ${resp.code}: ${resp.body?.string()}")
                    false
                } else {
                    true
                }
            }
        }

    private suspend fun delete(path: String): Boolean =
        withContext(Dispatchers.IO) {
            if (!isConfigured || !isAuthenticated) return@withContext false
            ensureFreshToken()
            executeWithAuthRetry {
                baseRequest(path).delete().build()
            }.use { resp ->
                if (!resp.isSuccessful) {
                    Log.e(TAG, "DELETE $path HTTP ${resp.code}: ${resp.body?.string()}")
                    false
                } else {
                    true
                }
            }
        }

    suspend fun uploadFile(
        bucket: String,
        localFilePath: String,
        contentType: String,
    ): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!isConfigured || !isAuthenticated) error("请先登录后再上传媒体")
                ensureFreshToken()
                val file = File(localFilePath)
                if (!file.exists() || file.length() == 0L) error("本地文件不存在")
                val ext = file.extension.lowercase(Locale.US).ifBlank {
                    when {
                        contentType.contains("wav") -> "wav"
                        contentType.contains("png") -> "png"
                        else -> "jpg"
                    }
                }
                val objectPath = "$currentUserId/${UUID.randomUUID().toString().replace("-", "").take(16)}.$ext"
                executeWithAuthRetry {
                    Request.Builder()
                        .url(storageUploadUrl(bucket, objectPath))
                        .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                        .header("Authorization", "Bearer ${session.accessToken}")
                        .header("x-upsert", "true")
                        .post(file.asRequestBody(contentType.toMediaType()))
                        .build()
                }.use { resp ->
                    if (!resp.isSuccessful) {
                        val err = resp.body?.string().orEmpty()
                        Log.e(TAG, "Storage upload $bucket/$objectPath HTTP ${resp.code}: $err")
                        error("上传失败 (HTTP ${resp.code})")
                    }
                    storagePublicUrl(bucket, objectPath)
                }
            }
        }

    suspend fun fetchSnapshot(): Result<CloudSnapshot> = runCatching {
        val uid = currentUserId
        if (uid.isBlank()) error("尚未登录")
        coroutineScope {
            val usersDef = async { getList<SupaUser>("app_users?select=*&order=created_at.asc") }
            val prefsDef = async {
                getList<SupaPreferences>("user_preferences?select=*&user_id=eq.${enc(uid)}")
            }
            val memoriesDef = async {
                getList<SupaMemory>("user_memories?select=*&user_id=eq.${enc(uid)}&order=created_at.desc")
            }
            val postsDef = async {
                getList<SupaPost>("explore_posts?select=*&order=created_at.desc&limit=120")
            }
            val visitsDef = async {
                getList<SupaVisitCard>(
                    "visit_cards?select=*&owner_user_id=eq.${enc(uid)}&order=created_at.desc"
                )
            }
            val convsDef = async {
                getList<SupaConversation>(
                    "chat_conversations?select=*&owner_user_id=eq.${enc(uid)}&order=last_message_at.desc"
                )
            }
            val msgsDef = async {
                getList<SupaMessage>("chat_messages?select=*&order=created_at.desc&limit=400").reversed()
            }
            val plansDef = async {
                getList<SupaPlan>(
                    "travel_plans?select=*&owner_user_id=eq.${enc(uid)}&order=created_at.desc"
                )
            }
            val interDef = async {
                getList<SupaInteraction>(
                    "user_interactions?select=user_id,post_id,kind&user_id=eq.${enc(uid)}"
                )
            }
            val memosDef = async {
                getList<SupaMemo>(
                    "user_memos?select=*&user_id=eq.${enc(uid)}&order=created_at.desc"
                )
            }
            val followsDef = async {
                getList<SupaFollow>("user_follows?select=follower_id,followee_id&limit=500")
            }
            val membersDef = async {
                getList<SupaGroupMember>("chat_room_members?select=conversation_id,user_id,role&limit=500")
            }
            val users = usersDef.await()
            CloudSnapshot(
                me = users.firstOrNull { it.id == uid },
                users = users,
                preferences = prefsDef.await().firstOrNull(),
                memories = memoriesDef.await(),
                posts = postsDef.await(),
                visitCards = visitsDef.await(),
                conversations = convsDef.await(),
                messages = msgsDef.await(),
                plans = plansDef.await(),
                interactions = interDef.await(),
                memos = memosDef.await(),
                follows = followsDef.await(),
                groupMembers = membersDef.await(),
            )
        }
    }

    suspend fun fetchMessages(conversationId: String): Result<List<SupaMessage>> = runCatching {
        getList<SupaMessage>(
            "chat_messages?select=*&conversation_id=eq.${enc(conversationId)}&order=created_at.desc&limit=200"
        ).reversed()
    }

    suspend fun fetchConversations(): Result<List<SupaConversation>> = runCatching {
        val uid = currentUserId
        getList(
            "chat_conversations?select=*&owner_user_id=eq.${enc(uid)}&order=last_message_at.desc"
        )
    }

    suspend fun insertMessage(msg: SupaMessage): Boolean =
        postJson(
            "chat_messages",
            json.encodeToString(
                MessageInsertPayload(
                    id = msg.id,
                    conversationId = msg.conversationId,
                    senderId = msg.senderId,
                    senderName = msg.senderName,
                    isMine = msg.isMine,
                    content = msg.content,
                    placeRef = msg.placeRef,
                    planRef = msg.planRef,
                    audioUrl = msg.audioUrl,
                )
            ),
        )

    suspend fun clearUnread(conversationId: String): Boolean =
        patchJson("chat_conversations?id=eq.${enc(conversationId)}", """{"unread_count":0}""")

    suspend fun upsertConversation(conv: SupaConversation): Boolean =
        postJson(
            "chat_conversations?on_conflict=id",
            json.encodeToString(
                ConversationUpsertPayload(
                    conv.id,
                    conv.kind,
                    conv.ownerUserId,
                    conv.peerUserId,
                    conv.title,
                    conv.subtitle,
                    conv.avatarKey,
                    conv.avatarSlot,
                    conv.topic,
                    conv.unreadCount,
                    conv.lastMessagePreview,
                )
            ),
            "resolution=merge-duplicates,return=minimal",
        )

    suspend fun updateVisitCardStatus(cardId: String, status: String): Boolean =
        patchJson("visit_cards?id=eq.${enc(cardId)}", """{"status":"$status"}""")

    suspend fun insertPost(post: SupaPost): Boolean =
        postJson(
            "explore_posts?on_conflict=id",
            json.encodeToString(
                PostUpsertPayload(
                    post.id,
                    post.authorId,
                    post.authorName,
                    post.title,
                    post.place,
                    post.city,
                    post.tag,
                    post.body,
                    post.address,
                    post.district,
                    post.coverKey,
                    post.photos,
                    post.lat,
                    post.lng,
                    post.isPublic,
                    post.likeCount,
                )
            ),
            "resolution=merge-duplicates,return=minimal",
        )

    suspend fun updatePostPublic(postId: String, isPublic: Boolean): Boolean =
        patchJson("explore_posts?id=eq.${enc(postId)}", """{"is_public":$isPublic}""")

    suspend fun setInteraction(postId: String, kind: String, active: Boolean): Boolean {
        val uid = currentUserId
        if (uid.isBlank()) return false
        return if (active) {
            postJson(
                "user_interactions?on_conflict=user_id,post_id,kind",
                json.encodeToString(SupaInteraction(uid, postId, kind)),
                "resolution=merge-duplicates,return=minimal",
            )
        } else {
            delete(
                "user_interactions?user_id=eq.${enc(uid)}&post_id=eq.${enc(postId)}&kind=eq.${enc(kind)}"
            )
        }
    }

    suspend fun upsertPlan(plan: SupaPlan): Boolean =
        postJson(
            "travel_plans?on_conflict=id",
            json.encodeToString(plan),
            "resolution=merge-duplicates,return=minimal",
        )

    suspend fun deletePlan(planId: String): Boolean =
        delete("travel_plans?id=eq.${enc(planId)}")

    suspend fun insertMemo(memo: SupaMemo): Boolean =
        postJson(
            "user_memos?on_conflict=id",
            json.encodeToString(
                MemoUpsertPayload(
                    memo.id,
                    memo.userId,
                    memo.timeLabel,
                    memo.content,
                    memo.audioUrl,
                    memo.synced,
                    memo.typed,
                )
            ),
            "resolution=merge-duplicates,return=minimal",
        )

    suspend fun updateMemoSynced(memoId: String, synced: Boolean): Boolean =
        patchJson("user_memos?id=eq.${enc(memoId)}", """{"synced":$synced}""")

    suspend fun deleteMemo(memoId: String): Boolean = delete("user_memos?id=eq.${enc(memoId)}")

    suspend fun upsertPreferences(prefs: Map<String, Float>, flags: Map<String, Boolean>): Boolean {
        val uid = currentUserId
        if (uid.isBlank()) return false
        return postJson(
            "user_preferences?on_conflict=user_id",
            json.encodeToString(SupaPreferences(uid, prefs, flags)),
            "resolution=merge-duplicates,return=minimal",
        )
    }

    suspend fun upsertMemory(id: String, content: String, source: String = "manual"): Boolean {
        val uid = currentUserId
        if (uid.isBlank()) return false
        return postJson(
            "user_memories?on_conflict=id",
            json.encodeToString(MemoryUpsertPayload(id, uid, content, source)),
            "resolution=merge-duplicates,return=minimal",
        )
    }

    suspend fun deleteMemory(id: String): Boolean = delete("user_memories?id=eq.${enc(id)}")

    suspend fun updateProfile(
        nickname: String,
        bio: String,
        petName: String,
        avatarUrl: String,
    ): Boolean {
        val uid = currentUserId
        if (uid.isBlank()) return false
        return patchJson(
            "app_users?id=eq.${enc(uid)}",
            json.encodeToString(ProfilePatchPayload(nickname, bio, petName, avatarUrl)),
        )
    }

    private suspend fun callLbsEdge(payload: String): String =
        withContext(Dispatchers.IO) {
            if (!isConfigured || !isAuthenticated) error("请先登录后使用位置服务")
            ensureFreshToken()
            val req =
                Request.Builder()
                    .url(funcUrl("lbs-proxy"))
                    .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                    .header("Authorization", "Bearer ${session.accessToken}")
                    .header("Content-Type", "application/json")
                    .post(payload.toRequestBody(jsonMedia))
                    .build()
            var resp = httpClient.newCall(req).execute()
            if (resp.code == 401 && session.refreshToken.isNotBlank()) {
                resp.close()
                if (refreshSession().isSuccess) {
                    val retryReq =
                        req.newBuilder()
                            .header("Authorization", "Bearer ${session.accessToken}")
                            .build()
                    resp = httpClient.newCall(retryReq).execute()
                }
            }
            resp.use { r ->
                val raw = r.body?.string().orEmpty()
                if (!r.isSuccessful) error("LBS 服务请求失败 (HTTP ${r.code})")
                raw
            }
        }

    private val hotSpotsCache = java.util.concurrent.ConcurrentHashMap<String, List<LbsPoi>>()
    private val poiSearchCache =
        java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<LbsPoi>>>()

    suspend fun searchPois(
        keyword: String,
        city: String = "",
        lat: Double? = null,
        lng: Double? = null,
        strictCity: Boolean = city.isNotBlank(),
    ): Result<List<LbsPoi>> =
        try {
            val cleanKw = keyword.trim()
            val cleanCity = city.trim()
            if (cleanKw.isBlank()) Result.success(emptyList())
            else {
                val geoBucket =
                    if (lat != null && lng != null) "${(lat * 50).toInt()}_${(lng * 50).toInt()}"
                    else ""
                val cacheKey = "$cleanKw|$cleanCity|$strictCity|$geoBucket"
                val now = System.currentTimeMillis()
                poiSearchCache[cacheKey]?.let { (ts, items) ->
                    if (now - ts < 300_000L) return Result.success(items)
                }
                val raw =
                    callLbsEdge(
                        json.encodeToString(
                            LbsPoiSearchRequest(
                                keyword = cleanKw,
                                city = cleanCity,
                                strictCity = strictCity,
                                lat = lat,
                                lng = lng,
                            )
                        )
                    )
                val parsed = json.decodeFromString<LbsPoiSearchResponse>(raw)
                if (!parsed.ok && parsed.error.isNotBlank()) Result.failure(IllegalStateException(parsed.error))
                else {
                    if (parsed.items.isNotEmpty()) poiSearchCache[cacheKey] = now to parsed.items
                    Result.success(parsed.items)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    suspend fun fetchCityHotSpots(
        city: String,
        category: String = "all",
        limit: Int = 12,
        lat: Double? = null,
        lng: Double? = null,
    ): Result<List<LbsPoi>> =
        try {
            val cleanCity = city.cityName()
            if (cleanCity.isBlank()) Result.success(emptyList())
            else {
                val cacheKey = "$cleanCity|$category|$limit"
                hotSpotsCache[cacheKey]?.let { return Result.success(it) }
                val raw =
                    callLbsEdge(
                        json.encodeToString(
                            LbsCityHotSpotsRequest(
                                city = cleanCity,
                                category = category,
                                limit = limit,
                                lat = lat,
                                lng = lng,
                            )
                        )
                    )
                val parsed = json.decodeFromString<LbsPoiSearchResponse>(raw)
                if (!parsed.ok && parsed.error.isNotBlank()) Result.failure(IllegalStateException(parsed.error))
                else {
                    if (parsed.items.isNotEmpty()) hotSpotsCache[cacheKey] = parsed.items
                    Result.success(parsed.items)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    suspend fun reverseGeocode(lat: Double, lng: Double): Result<LbsGeoResult> = runCatching {
        val raw = callLbsEdge(json.encodeToString(LbsReverseGeoRequest(lat = lat, lng = lng)))
        json.decodeFromString<LbsGeoResult>(raw)
    }

    suspend fun computeBatchRoute(stops: List<PlanStop>, mode: String): Result<LbsBatchRoute> =
        runCatching {
            if (stops.size < 2) {
                return@runCatching LbsBatchRoute(ok = true, mode = mode)
            }
            val reqBody =
                json.encodeToString(
                    LbsBatchRouteRequest(
                        mode = mode,
                        stops = stops.map { LbsStopCoord(it.lat, it.lng, it.name, it.legMode) },
                    )
                )
            val raw = callLbsEdge(reqBody)
            json.decodeFromString<LbsBatchRoute>(raw)
        }

    suspend fun computeSingleLegRoute(
        origin: PlanStop,
        dest: PlanStop,
        mode: String,
    ): Result<LbsRouteLeg> = runCatching {
        val apiMode = if (mode == "taxi") "driving" else mode
        val reqBody =
            json.encodeToString(
                LbsSingleRouteRequest(
                    mode = apiMode,
                    originLat = origin.lat,
                    originLng = origin.lng,
                    destLat = dest.lat,
                    destLng = dest.lng,
                )
            )
        val raw = callLbsEdge(reqBody)
        json.decodeFromString<LbsRouteLeg>(raw)
    }

    // M4 Social, Comments, Follows & Group Management
    private suspend fun callSocialEdge(payload: String): String =
        withContext(Dispatchers.IO) {
            if (!isConfigured || !isAuthenticated) error("请先登录")
            ensureFreshToken()
            val req =
                Request.Builder()
                    .url(funcUrl("social-engine"))
                    .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                    .header("Authorization", "Bearer ${session.accessToken}")
                    .header("Content-Type", "application/json")
                    .post(payload.toRequestBody(jsonMedia))
                    .build()
            var resp = httpClient.newCall(req).execute()
            if (resp.code == 401 && session.refreshToken.isNotBlank()) {
                resp.close()
                if (refreshSession().isSuccess) {
                    resp =
                        httpClient.newCall(
                            req.newBuilder().header("Authorization", "Bearer ${session.accessToken}").build()
                        ).execute()
                }
            }
            resp.use { r ->
                val raw = r.body?.string().orEmpty()
                if (!r.isSuccessful) error(runCatching { json.decodeFromString<SocialConvResp>(raw).error }.getOrNull()?.takeIf { it.isNotBlank() } ?: "社交服务请求失败 (HTTP ${r.code})")
                raw
            }
        }

    suspend fun sendMessageViaServer(msg: SupaMessage): Result<Boolean> = runCatching {
        callSocialEdge(
            json.encodeToString(
                SocialSendMsgReq(
                    id = msg.id,
                    conversationId = msg.conversationId,
                    content = msg.content,
                    placeRef = msg.placeRef,
                    planRef = msg.planRef,
                    audioUrl = msg.audioUrl,
                )
            )
        )
        true
    }

    suspend fun createGroup(name: String, memberIds: List<String>, topic: String = ""): Result<SupaConversation> =
        runCatching {
            val raw =
                callSocialEdge(
                    json.encodeToString(
                        SocialCreateGroupReq(name = name, memberUserIds = memberIds, topic = topic)
                    )
                )
            val parsed = json.decodeFromString<SocialConvResp>(raw)
            parsed.conversation ?: error(parsed.error.ifBlank { "创建群聊失败" })
        }

    suspend fun addGroupMembers(conversationId: String, memberIds: List<String>): Result<Boolean> =
        runCatching {
            callSocialEdge(json.encodeToString(SocialAddMembersReq(conversationId = conversationId, memberUserIds = memberIds)))
            true
        }

    suspend fun renameGroup(conversationId: String, name: String): Result<Boolean> =
        runCatching {
            callSocialEdge(json.encodeToString(SocialRenameGroupReq(conversationId = conversationId, name = name)))
            true
        }

    suspend fun fetchIncomingVisits(): Result<List<SupaVisitCard>> = runCatching {
        val raw = callSocialEdge(json.encodeToString(SocialVisitReq("incoming_visits")))
        json.decodeFromString<IncomingVisitsResp>(raw).cards
    }

    suspend fun startVisitTrial(cardId: String): Result<SupaConversation> = runCatching {
        val raw = callSocialEdge(json.encodeToString(SocialVisitReq("start_trial", cardId = cardId)))
        val response = json.decodeFromString<SocialConvResp>(raw)
        response.conversation ?: error(response.error.ifBlank { "试聊创建失败" })
    }

    suspend fun unlockTrial(conversationId: String): Result<SupaConversation> = runCatching {
        val raw = callSocialEdge(json.encodeToString(SocialVisitReq("unlock_trial", conversationId = conversationId)))
        val response = json.decodeFromString<SocialConvResp>(raw)
        response.conversation ?: error(response.error.ifBlank { "真人聊天解锁失败" })
    }

    suspend fun startDirectChat(peerUserId: String): Result<SupaConversation> = runCatching {
        val raw = callSocialEdge(json.encodeToString(SocialStartDirectReq(peerUserId = peerUserId)))
        val parsed = json.decodeFromString<SocialConvResp>(raw)
        parsed.conversation ?: error(parsed.error.ifBlank { "发起私聊失败" })
    }

    suspend fun clearConversationMessages(conversationId: String): Boolean =
        delete("chat_messages?conversation_id=eq.${enc(conversationId)}")

    suspend fun deleteConversation(conversationId: String): Boolean =
        delete("chat_conversations?id=eq.${enc(conversationId)}")

    suspend fun fetchPostComments(postId: String): Result<List<SupaComment>> = runCatching {
        getList("post_comments?select=*&post_id=eq.${enc(postId)}&order=created_at.asc&limit=100")
    }

    suspend fun insertComment(comment: SupaComment): Boolean =
        postJson(
            "post_comments",
            json.encodeToString(
                CommentInsertPayload(
                    id = comment.id,
                    postId = comment.postId,
                    authorId = comment.authorId,
                    authorName = comment.authorName,
                    authorAvatarKey = comment.authorAvatarKey,
                    authorAvatarUrl = comment.authorAvatarUrl,
                    content = comment.content,
                )
            ),
        )

    suspend fun deleteComment(commentId: String): Boolean =
        delete("post_comments?id=eq.${enc(commentId)}")

    suspend fun deletePost(postId: String): Boolean =
        delete("explore_posts?id=eq.${enc(postId)}")

    suspend fun setFollow(followeeId: String, follow: Boolean): Boolean {
        val uid = currentUserId
        if (uid.isBlank() || uid == followeeId) return false
        return if (follow) {
            postJson(
                "user_follows?on_conflict=follower_id,followee_id",
                json.encodeToString(SupaFollow(uid, followeeId)),
                "resolution=merge-duplicates,return=minimal",
            )
        } else {
            delete("user_follows?follower_id=eq.${enc(uid)}&followee_id=eq.${enc(followeeId)}")
        }
    }

    // M7 Multi-Constraint Planner, Explainable Audit & Millisecond Local Repair
    private suspend fun callPlannerEdge(payload: String): String =
        withContext(Dispatchers.IO) {
            if (!isConfigured || !isAuthenticated) error("请先登录后使用智能排程引擎")
            ensureFreshToken()
            val req =
                Request.Builder()
                    .url(funcUrl("planner-engine"))
                    .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                    .header("Authorization", "Bearer ${session.accessToken}")
                    .header("Content-Type", "application/json")
                    .post(payload.toRequestBody(jsonMedia))
                    .build()
            var resp = httpClient.newCall(req).execute()
            if (resp.code == 401 && session.refreshToken.isNotBlank()) {
                resp.close()
                if (refreshSession().isSuccess) {
                    resp =
                        httpClient.newCall(
                            req.newBuilder().header("Authorization", "Bearer ${session.accessToken}").build()
                        ).execute()
                }
            }
            resp.use { r ->
                val raw = r.body?.string().orEmpty()
                if (!r.isSuccessful) error("排程引擎请求失败 (HTTP ${r.code})")
                raw
            }
        }

    suspend fun generateSmartPlan(
        city: String,
        days: Int,
        candidateStops: List<PlanStop>,
        flags: Map<String, Boolean>,
        travelMode: String,
        autoFill: Boolean = true,
        startWeekday: Int? = null,
        ensureMeals: Boolean = false,
        allowMultiCity: Boolean = false,
        hotelAnchor: PlanStop? = null,
        dayHotels: Map<Int, PlanStop> = emptyMap(),
        firstDayStart: String? = null,
        lastDayEnd: String? = null,
        dailyBudgetCny: Int = 0,
        companionType: String = "solo",
        onStep: ((Int, String) -> Unit)? = null,
    ): Result<PlannerGenerateResp> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!isConfigured || !isAuthenticated) error("请先登录后使用智能排程引擎")
                ensureFreshToken()
                val dtoStops =
                    candidateStops.map {
                        PlannerStopDto(
                            name = it.name,
                            city = it.city,
                            address = it.address,
                            lat = it.lat,
                            lng = it.lng,
                            coverKey = it.coverKey,
                            startTime = it.startTime,
                            endTime = it.endTime,
                            durationMin = it.durationMin,
                            isIndoor = it.isIndoor.takeIf { known -> known },
                            isMeal = it.isMeal.takeIf { known -> known },
                            tip = it.tip,
                        )
                    }
                fun PlanStop.toAnchorDto() =
                    PlannerStopDto(
                        name = name,
                        city = city,
                        address = address,
                        lat = lat,
                        lng = lng,
                        coverKey = coverKey,
                    )
                val wantStream = onStep != null
                val payload =
                    json.encodeToString(
                        PlannerGenerateReq(
                            city = city,
                            days = days,
                            candidateStops = dtoStops,
                            flags = flags,
                            travelMode = travelMode,
                            autoFill = autoFill,
                            startWeekday = startWeekday,
                            ensureMeals = ensureMeals,
                            allowMultiCity = allowMultiCity,
                            hotelAnchor = hotelAnchor?.toAnchorDto(),
                            dayHotels = dayHotels.mapKeys { it.key.toString() }.mapValues { it.value.toAnchorDto() },
                            firstDayStart = firstDayStart,
                            lastDayEnd = lastDayEnd,
                            dailyBudgetCny = dailyBudgetCny,
                            companionType = companionType,
                            stream = wantStream,
                        )
                    )
                if (!wantStream) {
                    val raw = callPlannerEdge(payload)
                    val parsed = json.decodeFromString<PlannerGenerateResp>(raw)
                    if (!parsed.ok) error(parsed.error.ifBlank { "智能排程失败" })
                    return@runCatching parsed
                }
                val req =
                    Request.Builder()
                        .url(funcUrl("planner-engine"))
                        .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                        .header("Authorization", "Bearer ${session.accessToken}")
                        .header("Content-Type", "application/json")
                        .header("Accept", "text/event-stream")
                        .post(payload.toRequestBody(jsonMedia))
                        .build()
                var resp = httpClient.newCall(req).execute()
                if (resp.code == 401 && session.refreshToken.isNotBlank()) {
                    resp.close()
                    if (refreshSession().isSuccess) {
                        resp =
                            httpClient.newCall(
                                req.newBuilder().header("Authorization", "Bearer ${session.accessToken}").build()
                            ).execute()
                    }
                }
                resp.use { r ->
                    if (!r.isSuccessful) error("排程引擎请求失败 (HTTP ${r.code})")
                    val ct = r.header("Content-Type").orEmpty()
                    if (!ct.contains("text/event-stream")) {
                        val raw = r.body?.string().orEmpty()
                        val parsed = json.decodeFromString<PlannerGenerateResp>(raw)
                        if (!parsed.ok) error(parsed.error.ifBlank { "智能排程失败" })
                        return@runCatching parsed
                    }
                    val reader = r.body?.charStream()?.buffered() ?: error("排程流为空")
                    var currentEvent = ""
                    var finalResp: PlannerGenerateResp? = null
                    var errMsg = ""
                    while (true) {
                        val line = reader.readLine() ?: break
                        when {
                            line.startsWith("event:") -> currentEvent = line.removePrefix("event:").trim()
                            line.startsWith("data:") -> {
                                val dataStr = line.removePrefix("data:").trim()
                                when (currentEvent) {
                                    "step" -> {
                                        val st = runCatching { json.decodeFromString<SseStepPayload>(dataStr) }.getOrNull()
                                        if (st != null && st.text.isNotBlank()) onStep?.invoke(st.step, st.text)
                                    }
                                    "result" -> {
                                        finalResp = json.decodeFromString<PlannerGenerateResp>(dataStr)
                                    }
                                    "error" -> errMsg = dataStr
                                }
                            }
                        }
                    }
                    val parsed = finalResp ?: error(errMsg.ifBlank { "智能排程未返回结果" })
                    if (!parsed.ok) error(parsed.error.ifBlank { "智能排程失败" })
                    parsed
                }
            }
        }

    suspend fun auditPlan(
        daysPlan: List<PlannerDayDto>,
        flags: Map<String, Boolean>,
        travelMode: String,
    ): Result<PlannerAuditResp> = runCatching {
        val raw =
            callPlannerEdge(
                json.encodeToString(
                    PlannerAuditReq(
                        daysPlan = daysPlan,
                        flags = flags,
                        travelMode = travelMode,
                    )
                )
            )
        val parsed = json.decodeFromString<PlannerAuditResp>(raw)
        if (!parsed.ok) error(parsed.error.ifBlank { "行程体检失败" })
        parsed
    }

    suspend fun repairPlanDay(
        daysPlan: List<PlannerDayDto>,
        targetDay: Int,
        scenario: String,
        targetStopName: String? = null,
        newStop: PlanStop? = null,
        rainWindow: String = "14:00-18:00",
        delayMinutes: Int = 90,
        flags: Map<String, Boolean>,
        travelMode: String,
    ): Result<PlannerRepairResp> = runCatching {
        val newDto =
            newStop?.let {
                PlannerStopDto(
                    name = it.name,
                    city = it.city,
                    address = it.address,
                    lat = it.lat,
                    lng = it.lng,
                    coverKey = it.coverKey,
                )
            }
        val raw =
            callPlannerEdge(
                json.encodeToString(
                    PlannerRepairReq(
                        daysPlan = daysPlan,
                        targetDay = targetDay,
                        scenario = scenario,
                        targetStopName = targetStopName,
                        newStop = newDto,
                        rainWindow = rainWindow,
                        delayMinutes = delayMinutes,
                        flags = flags,
                        travelMode = travelMode,
                    )
                )
            )
        val parsed = json.decodeFromString<PlannerRepairResp>(raw)
        if (!parsed.ok) error(parsed.error.ifBlank { "局部修复失败" })
        parsed
    }

    // M6 DeepSeek Official AI Engine (Streaming Chat, Guide Parsing, Visit Generator, Memory Extraction)
    private val aiHttpClient: OkHttpClient =
        httpClient.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(150, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .build()

    private suspend fun callAiEdge(payload: String): String =
        withContext(Dispatchers.IO) {
            if (!isConfigured || !isAuthenticated) error("请先登录后使用智能助手")
            ensureFreshToken()
            val req =
                Request.Builder()
                    .url(funcUrl("ai-engine"))
                    .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                    .header("Authorization", "Bearer ${session.accessToken}")
                    .header("Content-Type", "application/json")
                    .post(payload.toRequestBody(jsonMedia))
                    .build()
            var resp = aiHttpClient.newCall(req).execute()
            if (resp.code == 401 && session.refreshToken.isNotBlank()) {
                resp.close()
                if (refreshSession().isSuccess) {
                    resp =
                        aiHttpClient.newCall(
                            req.newBuilder().header("Authorization", "Bearer ${session.accessToken}").build()
                        ).execute()
                }
            }
            resp.use { r ->
                val raw = r.body?.string().orEmpty()
                if (!r.isSuccessful) error(runCatching { json.decodeFromString<AiVisitGenResp>(raw).error }.getOrNull()?.takeIf { it.isNotBlank() } ?: "智能助手请求失败 (HTTP ${r.code})")
                raw
            }
        }

    suspend fun ensureCompanionConversation(): Result<SupaConversation> =
        runCatching {
            val raw = callAiEdge(json.encodeToString(EnsureCompanionReq()))
            val parsed = json.decodeFromString<EnsureCompanionResp>(raw)
            if (!parsed.ok || parsed.conversation == null) {
                error(parsed.error.ifBlank { "专属 AI 会话初始化失败" })
            }
            parsed.conversation
        }

    suspend fun streamAiChat(
        conversationId: String,
        userText: String,
        activePlanId: String = "",
        webSearch: Boolean = true,
        webContext: String = "",
        cityHint: String = "",
        planSnapshot: String = "",
        userLat: Double? = null,
        userLng: Double? = null,
        onDelta: (String) -> Unit,
    ): Result<AiChatResp> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!isConfigured || !isAuthenticated) error("请先登录后使用 AI 对话")
                ensureFreshToken()
                val body =
                    json.encodeToString(
                        AiChatReq(
                            conversationId = conversationId,
                            userText = userText,
                            stream = true,
                            activePlanId = activePlanId,
                            webSearch = webSearch,
                            webContext = webContext,
                            cityHint = cityHint,
                            planSnapshot = planSnapshot,
                            userLat = userLat,
                            userLng = userLng,
                        )
                    )
                val req =
                    Request.Builder()
                        .url(funcUrl("ai-engine"))
                        .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                        .header("Authorization", "Bearer ${session.accessToken}")
                        .header("Content-Type", "application/json")
                        .header("Accept", "text/event-stream")
                        .post(body.toRequestBody(jsonMedia))
                        .build()
                var resp = aiHttpClient.newCall(req).execute()
                if (resp.code == 401 && session.refreshToken.isNotBlank()) {
                    resp.close()
                    if (refreshSession().isSuccess) {
                        resp =
                            aiHttpClient.newCall(
                                req.newBuilder().header("Authorization", "Bearer ${session.accessToken}").build()
                            ).execute()
                    }
                }
                resp.use { r ->
                    if (!r.isSuccessful) {
                        val err = r.body?.string().orEmpty()
                        error("回复响应失败 (HTTP ${r.code}): ${err.take(80)}")
                    }
                    val contentType = r.header("Content-Type").orEmpty()
                    if (!contentType.contains("text/event-stream")) {
                        val raw = r.body?.string().orEmpty()
                        val parsed = json.decodeFromString<AiChatResp>(raw)
                        if (!parsed.ok) error(parsed.error.ifBlank { "AI 回复失败" })
                        return@runCatching parsed
                    }
                    val reader = r.body?.charStream()?.buffered() ?: error("空流响应")
                    var currentEvent = ""
                    val full = StringBuilder()
                    var doneMsg: SupaMessage? = null
                    var elapsed = 0
                    var streamErr = ""
                    while (true) {
                        val line = reader.readLine() ?: break
                        when {
                            line.startsWith("event:") -> currentEvent = line.removePrefix("event:").trim()
                            line.startsWith("data:") -> {
                                val dataStr = line.removePrefix("data:").trim()
                                when (currentEvent) {
                                    "delta" -> {
                                        val d = runCatching { json.decodeFromString<AiStreamDelta>(dataStr) }.getOrNull()?.delta.orEmpty()
                                        if (d.isNotEmpty()) {
                                            full.append(d)
                                            onDelta(d)
                                        }
                                    }
                                    "done" -> {
                                        val dn = runCatching { json.decodeFromString<AiStreamDone>(dataStr) }.getOrNull()
                                        doneMsg = dn?.message
                                        elapsed = dn?.elapsedMs ?: 0
                                    }
                                    "error" -> {
                                        val dn = runCatching { json.decodeFromString<AiStreamDone>(dataStr) }.getOrNull()
                                        streamErr = dn?.error ?: dataStr
                                    }
                                }
                            }
                        }
                    }
                    if (streamErr.isNotBlank() && full.isEmpty()) error(streamErr)
                    AiChatResp(
                        ok = true,
                        model = "deepseek-chat",
                        elapsedMs = elapsed,
                        reply = full.toString(),
                        placeRef = doneMsg?.placeRef,
                        message = doneMsg,
                    )
                }
            }
        }

    suspend fun parseTravelGuide(text: String, cityHint: String = ""): Result<AiGuideParseResp> =
        runCatching {
            val raw = callAiEdge(json.encodeToString(AiGuideParseReq(text = text.trim(), cityHint = cityHint.trim())))
            val parsed = json.decodeFromString<AiGuideParseResp>(raw)
            if (!parsed.ok) error(parsed.error.ifBlank { "攻略解析失败" })
            parsed
        }

    suspend fun parseNlTripDraft(
        prompt: String,
        cityHint: String = "",
        answers: Map<String, String> = emptyMap(),
        history: List<NlHistoryMsg> = emptyList(),
        onStep: ((Int, String) -> Unit)? = null,
    ): Result<AiNlDraftResp> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!isConfigured || !isAuthenticated) error("请先登录后使用智能助手")
                ensureFreshToken()
                val wantStream = onStep != null
                val payload =
                    json.encodeToString(
                        AiNlDraftReq(
                            prompt = prompt.trim(),
                            cityHint = cityHint.trim(),
                            answers = answers,
                            history = history,
                            stream = wantStream,
                        )
                    )
                if (!wantStream) {
                    val raw = callAiEdge(payload)
                    val parsed = json.decodeFromString<AiNlDraftResp>(raw)
                    if (!parsed.ok) error(parsed.error.ifBlank { "AI 理解旅行想法失败" })
                    return@runCatching parsed
                }
                val req =
                    Request.Builder()
                        .url(funcUrl("ai-engine"))
                        .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                        .header("Authorization", "Bearer ${session.accessToken}")
                        .header("Content-Type", "application/json")
                        .header("Accept", "text/event-stream")
                        .post(payload.toRequestBody(jsonMedia))
                        .build()
                var resp = aiHttpClient.newCall(req).execute()
                if (resp.code == 401 && session.refreshToken.isNotBlank()) {
                    resp.close()
                    if (refreshSession().isSuccess) {
                        resp =
                            aiHttpClient.newCall(
                                req.newBuilder().header("Authorization", "Bearer ${session.accessToken}").build()
                            ).execute()
                    }
                }
                resp.use { r ->
                    if (!r.isSuccessful) error("智能助手请求失败 (HTTP ${r.code})")
                    val ct = r.header("Content-Type").orEmpty()
                    if (!ct.contains("text/event-stream")) {
                        val raw = r.body?.string().orEmpty()
                        val parsed = json.decodeFromString<AiNlDraftResp>(raw)
                        if (!parsed.ok) error(parsed.error.ifBlank { "AI 理解旅行想法失败" })
                        return@runCatching parsed
                    }
                    val reader = r.body?.charStream()?.buffered() ?: error("AI 流响应为空")
                    var currentEvent = ""
                    var finalResp: AiNlDraftResp? = null
                    var errMsg = ""
                    while (true) {
                        val line = reader.readLine() ?: break
                        when {
                            line.startsWith("event:") -> currentEvent = line.removePrefix("event:").trim()
                            line.startsWith("data:") -> {
                                val dataStr = line.removePrefix("data:").trim()
                                when (currentEvent) {
                                    "step" -> {
                                        val st = runCatching { json.decodeFromString<SseStepPayload>(dataStr) }.getOrNull()
                                        if (st != null && st.text.isNotBlank()) onStep?.invoke(st.step, st.text)
                                    }
                                    "result" -> {
                                        finalResp = json.decodeFromString<AiNlDraftResp>(dataStr)
                                    }
                                    "error" -> errMsg = dataStr
                                }
                            }
                        }
                    }
                    val parsed = finalResp ?: error(errMsg.ifBlank { "AI 未返回草稿结果" })
                    if (!parsed.ok) error(parsed.error.ifBlank { "AI 理解旅行想法失败" })
                    parsed
                }
            }
        }

    suspend fun parseBookingScreenshotText(
        text: String,
        cityHint: String = "",
    ): Result<AiBookingParseResp> = runCatching {
        val raw = callAiEdge(json.encodeToString(AiBookingParseReq(text = text.trim(), cityHint = cityHint.trim())))
        val parsed = json.decodeFromString<AiBookingParseResp>(raw)
        if (!parsed.ok) error(parsed.error.ifBlank { "订单截图解析失败" })
        parsed
    }

    suspend fun generateVisitCard(
        intent: String,
        planId: String? = null,
        onMatch: ((VisitMatchPreview) -> Unit)? = null,
        onTurn: ((VisitRound, String) -> Unit)? = null,
    ): Result<AiVisitGenResp> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!isConfigured || !isAuthenticated) error("请先登录后使用智能助手")
                ensureFreshToken()
                val wantStream = onMatch != null || onTurn != null
                val payload =
                    json.encodeToString(
                        AiVisitGenReq(
                            intent = intent.trim(),
                            planId = planId,
                            stream = wantStream,
                        )
                    )
                if (!wantStream) {
                    val raw = callAiEdge(payload)
                    val parsed = json.decodeFromString<AiVisitGenResp>(raw)
                    if (!parsed.ok || parsed.card == null) error(parsed.error.ifBlank { "串门卡片生成失败" })
                    return@runCatching parsed
                }
                val req =
                    Request.Builder()
                        .url(funcUrl("ai-engine"))
                        .header("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                        .header("Authorization", "Bearer ${session.accessToken}")
                        .header("Content-Type", "application/json")
                        .header("Accept", "text/event-stream")
                        .post(payload.toRequestBody(jsonMedia))
                        .build()
                var resp = aiHttpClient.newCall(req).execute()
                if (resp.code == 401 && session.refreshToken.isNotBlank()) {
                    resp.close()
                    if (refreshSession().isSuccess) {
                        resp =
                            aiHttpClient.newCall(
                                req.newBuilder().header("Authorization", "Bearer ${session.accessToken}").build()
                            ).execute()
                    }
                }
                resp.use { r ->
                    val ct = r.header("Content-Type").orEmpty()
                    if (!r.isSuccessful) {
                        val errRaw = r.body?.string().orEmpty()
                        val msg =
                            runCatching { json.decodeFromString<AiVisitGenResp>(errRaw).error }
                                .getOrNull()
                                ?.takeIf { it.isNotBlank() }
                                ?: "串门暂时未遇到合适的新朋友"
                        error(msg)
                    }
                    if (!ct.contains("text/event-stream")) {
                        val raw = r.body?.string().orEmpty()
                        val parsed = json.decodeFromString<AiVisitGenResp>(raw)
                        if (!parsed.ok || parsed.card == null) error(parsed.error.ifBlank { "串门卡片生成失败" })
                        return@runCatching parsed
                    }
                    val reader = r.body?.charStream()?.buffered() ?: error("串门流响应为空")
                    var currentEvent = ""
                    var finalResp: AiVisitGenResp? = null
                    var errMsg = ""
                    while (true) {
                        val line = reader.readLine() ?: break
                        when {
                            line.startsWith("event:") -> currentEvent = line.removePrefix("event:").trim()
                            line.startsWith("data:") -> {
                                val dataStr = line.removePrefix("data:").trim()
                                when (currentEvent) {
                                    "match" -> {
                                        runCatching { json.decodeFromString<VisitMatchPreview>(dataStr) }
                                            .getOrNull()
                                            ?.let { onMatch?.invoke(it) }
                                    }
                                    "turn" -> {
                                        runCatching { json.decodeFromString<VisitStreamTurn>(dataStr) }
                                            .getOrNull()
                                            ?.let { t ->
                                                if (t.visitor.isNotBlank() && t.host.isNotBlank()) {
                                                    onTurn?.invoke(VisitRound(t.round, t.visitor, t.host), t.vibe)
                                                }
                                            }
                                    }
                                    "done" -> {
                                        finalResp = runCatching { json.decodeFromString<AiVisitGenResp>(dataStr) }.getOrNull()
                                    }
                                    "error" -> {
                                        errMsg =
                                            runCatching { json.decodeFromString<AiVisitGenResp>(dataStr).error }
                                                .getOrNull()
                                                ?.takeIf { it.isNotBlank() }
                                                ?: dataStr
                                    }
                                }
                            }
                        }
                    }
                    val parsed = finalResp ?: error(errMsg.ifBlank { "这趟溜达没撞见同频旅友" })
                    if (!parsed.ok || parsed.card == null) error(parsed.error.ifBlank { "串门卡片生成失败" })
                    parsed
                }
            }
        }

    suspend fun extractMemoriesFromMemos(): Result<AiExtractMemoriesResp> = runCatching {
        val raw = callAiEdge(json.encodeToString(AiExtractMemoriesReq()))
        val parsed = json.decodeFromString<AiExtractMemoriesResp>(raw)
        if (!parsed.ok) error(parsed.error.ifBlank { "记忆提炼失败" })
        parsed
    }
}
