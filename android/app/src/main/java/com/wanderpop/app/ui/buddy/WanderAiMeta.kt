package com.wanderpop.app.ui.buddy

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private const val WP_META_OPEN = "<wp_meta>"
private const val WP_META_CLOSE = "</wp_meta>"

private val wpMetaJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

@Serializable
data class WpPlaceCard(
    val name: String = "",
    val city: String = "",
    val reason: String = "",
    val tip: String = "",
    val postId: String? = null,
    val lat: Double? = null,
    val lng: Double? = null,
    val address: String = "",
    val coverKey: String = "",
)

@Serializable
data class WpChangeItem(
    val day: Int = 1,
    val action: String = "replace",
    val target: String = "",
    val newName: String = "",
    val newLat: Double? = null,
    val newLng: Double? = null,
    val address: String = "",
    val reason: String = "",
)

@Serializable
data class WpTripChange(
    val planId: String = "",
    val planTitle: String = "",
    val summary: String = "",
    val items: List<WpChangeItem> = emptyList(),
)

@Serializable
data class WpMeta(
    val places: List<WpPlaceCard> = emptyList(),
    val followups: List<String> = emptyList(),
    val change: WpTripChange? = null,
    val sources: List<WebSource> = emptyList(),
    val auditScore: Int? = null,
    val auditGrade: String = "",
)

/** 把消息 content 拆成「干净正文」和「结构化卡片元数据」；解析失败退化为纯文本。 */
fun extractWpContent(raw: String): Pair<String, WpMeta?> {
    if (raw.isBlank()) return raw to null
    val idx = raw.indexOf(WP_META_OPEN)
    if (idx < 0) return raw to null
    val clean = raw.substring(0, idx).trimEnd()
    var tail = raw.substring(idx + WP_META_OPEN.length)
    val closeIdx = tail.indexOf(WP_META_CLOSE)
    if (closeIdx >= 0) tail = tail.substring(0, closeIdx)
    val meta = runCatching { wpMetaJson.decodeFromString<WpMeta>(tail.trim()) }.getOrNull()
    return clean to meta
}

fun cleanWpPreview(text: String): String = text.substringBefore(WP_META_OPEN).trim()

private fun matchesWpStop(stop: PlanStop, target: String): Boolean {
    if (target.isBlank()) return false
    return stop.name == target ||
        (target.length >= 2 && stop.name.contains(target)) ||
        (stop.name.length >= 2 && target.contains(stop.name))
}

/** 纯函数：把预览卡里的 replace/remove/add 应用到 Plan，保留未涉及站点与待安排池。 */
fun applyWpTripChange(plan: Plan, change: WpTripChange): Plan {
    val totalDays = plan.days.coerceAtLeast(1)
    val fallbackLat = plan.resolvedStops().firstOrNull()?.lat ?: 34.2190
    val fallbackLng = plan.resolvedStops().firstOrNull()?.lng ?: 108.9640
    val planCity = plan.resolvedStops().firstOrNull()?.city?.ifBlank { null } ?: "西安"
    val relevant = change.items.filter { it.day in 1..totalDays }
    if (relevant.isEmpty()) return plan

    return plan.editItineraryDays { dayZeroIdx, original ->
        val dayNum = dayZeroIdx + 1
        val itemsForDay = relevant.filter { it.day == dayNum }
        var list = original
        for (item in itemsForDay) {
            when (item.action) {
                "remove" -> {
                    val idx = list.indexOfFirst { matchesWpStop(it, item.target) }
                    if (idx >= 0) list = list.toMutableList().apply { removeAt(idx) }
                }
                "replace" -> {
                    val idx = list.indexOfFirst { matchesWpStop(it, item.target) }
                    if (idx >= 0 && item.newName.isNotBlank()) {
                        val old = list[idx]
                        val replacement =
                            PlanStop(
                                name = item.newName,
                                city = old.city.ifBlank { planCity },
                                address = item.address,
                                lat = item.newLat ?: old.lat,
                                lng = item.newLng ?: old.lng,
                                coverKey = old.coverKey.ifBlank { "art_xian" },
                                dayIndex = dayNum,
                                startTime = old.startTime,
                                endTime = old.endTime,
                                durationMin = old.durationMin,
                                tip = item.reason.ifBlank { old.tip },
                                userNote = old.userNote,
                            )
                        list = list.toMutableList().apply { set(idx, replacement) }
                    }
                }
                "add" -> {
                    if (item.newName.isNotBlank() && list.none { matchesWpStop(it, item.newName) }) {
                        list =
                            list +
                                PlanStop(
                                    name = item.newName,
                                    city = planCity,
                                    address = item.address,
                                    lat = item.newLat ?: fallbackLat,
                                    lng = item.newLng ?: fallbackLng,
                                    coverKey = "art_xian",
                                    dayIndex = dayNum,
                                    durationMin = 90,
                                    tip = item.reason,
                                )
                    }
                }
            }
        }
        list
    }
}
