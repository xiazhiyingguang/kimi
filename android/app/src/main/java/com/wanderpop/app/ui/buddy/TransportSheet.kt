package com.wanderpop.app.ui.buddy

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsBike
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.tencent.tencentmap.mapsdk.maps.model.LatLng
import com.wanderpop.app.core.map.MapDayBadge
import com.wanderpop.app.core.map.MapRouteSegment
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

data class LegTransportAdvice(
    val effectiveMode: String,
    val distanceMeters: Int,
    val durationMinutes: Int,
    val recommendedMode: String,
    val warningMessage: String?,
    val summaryText: String,
)

data class TransportOptionSpec(
    val key: String,
    val label: String,
    val navLabel: String,
    val icon: ImageVector,
)

val AllTransportOptions =
    listOf(
        TransportOptionSpec("walking", "步行", "步行导航", Icons.AutoMirrored.Rounded.DirectionsWalk),
        TransportOptionSpec("bicycling", "骑行", "骑行导航", Icons.AutoMirrored.Rounded.DirectionsBike),
        TransportOptionSpec("taxi", "打车", "打车导航", Icons.Rounded.LocalTaxi),
        TransportOptionSpec("driving", "驾车", "驾车导航", Icons.Rounded.DirectionsCar),
        TransportOptionSpec("transit", "公共交通", "公交导航", Icons.Rounded.DirectionsTransit),
    )

fun transportIconFor(mode: String): ImageVector =
    AllTransportOptions.firstOrNull { it.key == mode }?.icon
        ?: Icons.AutoMirrored.Rounded.DirectionsWalk

fun transportLabelFor(mode: String): String =
    AllTransportOptions.firstOrNull { it.key == mode }?.label ?: "步行"

fun estimateLegMetrics(origin: PlanStop, dest: PlanStop, mode: String): Pair<Int, Int> {
    val straight = haversineMeters(origin.lat, origin.lng, dest.lat, dest.lng).coerceAtLeast(100)
    return when (mode) {
        "walking" -> {
            val dist = (straight * 1.24).toInt()
            dist to (dist / 76).coerceAtLeast(2)
        }
        "bicycling" -> {
            val dist = (straight * 1.28).toInt()
            dist to (dist / 210).coerceAtLeast(2)
        }
        "driving", "taxi" -> {
            val dist = (straight * 1.34).toInt()
            dist to (dist / 420 + 3).coerceAtLeast(3)
        }
        else -> { // transit
            val dist = (straight * 1.38).toInt()
            val mins = if (dist < 1000) (dist / 80 + 4) else (dist / 260 + 9)
            dist to mins.coerceAtLeast(5)
        }
    }
}

fun estimateTaxiFareYuan(distanceMeters: Int): Int {
    val km = distanceMeters / 1000.0
    if (km <= 3.0) return 10
    return (10.0 + (km - 3.0) * 2.4).toInt().coerceAtLeast(10)
}

fun smartRecommendedModeForDistance(straightMeters: Int): String =
    when {
        straightMeters <= 1200 -> "walking"
        straightMeters <= 2400 -> "bicycling"
        straightMeters <= 12000 -> "transit"
        else -> "taxi"
    }

fun evaluateLegTransport(
    origin: PlanStop,
    dest: PlanStop,
    defaultMode: String,
    cachedLeg: LbsRouteLeg? = null,
): LegTransportAdvice {
    val effectiveMode = dest.legMode.ifBlank { defaultMode }
    val straight = haversineMeters(origin.lat, origin.lng, dest.lat, dest.lng)
    val (estDist, estMin) = estimateLegMetrics(origin, dest, effectiveMode)
    val useCached =
        cachedLeg != null &&
            cachedLeg.distanceMeters > 0 &&
            (cachedLeg.mode == effectiveMode || (effectiveMode == "taxi" && cachedLeg.mode == "driving"))
    val dist = if (useCached) cachedLeg!!.distanceMeters else estDist
    val mins = if (useCached) cachedLeg!!.durationMinutes else estMin
    val rec = smartRecommendedModeForDistance(straight)
    val distLabel = formatDistanceMeters(dist)

    val warning =
        when {
            effectiveMode == "walking" && (dist > 2000 || mins > 26) -> {
                val alt = if (dist > 10000) "打车或驾车" else "公共交通或打车"
                "步行 $distLabel（约 ${mins} 分钟）过远，建议改乘$alt"
            }
            effectiveMode == "bicycling" && (dist > 6000 || mins > 30) ->
                "骑行 $distLabel（约 ${mins} 分钟）偏累，建议改乘公共交通或打车"
            (effectiveMode == "driving" || effectiveMode == "taxi") && dist < 550 ->
                "相距仅 $distLabel，步行约 ${(dist / 75).coerceAtLeast(3)} 分钟更方便"
            else -> null
        }

    val summary =
        when {
            effectiveMode == "taxi" -> "打车 $distLabel · 约 ${estimateTaxiFareYuan(dist)} 元 · ${mins} 分钟"
            useCached && cachedLeg!!.summary.isNotBlank() -> cachedLeg.summary
            else -> "${transportLabelFor(effectiveMode)} $distLabel · 约 ${mins} 分钟"
        }

    return LegTransportAdvice(
        effectiveMode = effectiveMode,
        distanceMeters = dist,
        durationMinutes = mins,
        recommendedMode = rec,
        warningMessage = warning,
        summaryText = summary,
    )
}

/**
 * Clickable per-leg transport connector between Stop A and Stop B.
 * Automatically surfaces an intelligent warning chip when distance exceeds comfortable threshold.
 */
@Composable
fun LegTransportConnector(
    origin: PlanStop,
    dest: PlanStop,
    defaultMode: String,
    cachedLeg: LbsRouteLeg? = null,
    onClick: () -> Unit,
) {
    val advice = remember(origin, dest, defaultMode, cachedLeg) {
        evaluateLegTransport(origin, dest, defaultMode, cachedLeg)
    }
    Column(
        Modifier.fillMaxWidth().padding(start = 18.dp, top = 2.dp, bottom = 2.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            Modifier.clip(CircleShape)
                .background(if (advice.warningMessage != null) Peach else Wash)
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                transportIconFor(advice.effectiveMode),
                null,
                Modifier.size(14.dp),
                if (advice.warningMessage != null) Red else Pine,
            )
            Label(
                advice.summaryText,
                11,
                if (advice.warningMessage != null) Red else Pine,
                true,
                lines = 1,
                modifier = Modifier.weight(1f, false),
            )
            if (dest.legMode.isNotBlank()) {
                Label("已定制", 10, Leaf, true)
            }
            Icon(
                Icons.Rounded.ChevronRight,
                "切换交通方式",
                Modifier.size(15.dp),
                if (advice.warningMessage != null) Red else Gray,
            )
        }
        if (advice.warningMessage != null) {
            Row(
                Modifier.clip(RoundedCornerShape(10.dp))
                    .background(Peach.copy(.75f))
                    .clickable(onClick = onClick)
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(Icons.Rounded.TipsAndUpdates, null, Modifier.size(13.dp), Red)
                Label(advice.warningMessage, 11, Red, true, Modifier.weight(1f, false), 2)
                Label("去更换 ›", 11, Ink, true)
            }
        }
    }
}

/**
 * Per-Leg Transport Selector Bottom Sheet (modeled after 圆周旅迹's 交通信息 sheet + smart advice).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransportModeSheet(
    origin: PlanStop,
    dest: PlanStop,
    currentMode: String,
    onDismiss: () -> Unit,
    onSelectMode: (String) -> Unit,
) {
    val context = LocalContext.current
    var selected by remember(origin.name, dest.name, currentMode) { mutableStateOf(currentMode) }
    val straight = remember(origin, dest) { haversineMeters(origin.lat, origin.lng, dest.lat, dest.lng) }
    val recommended = remember(straight) { smartRecommendedModeForDistance(straight) }
    var liveMetrics by remember(origin.name, dest.name) { mutableStateOf<Map<String, LbsRouteLeg>>(emptyMap()) }
    var loading by remember(origin.name, dest.name) { mutableStateOf(true) }

    // Fetch live Tencent LBS routes for all 4 underlying modes in parallel!
    LaunchedEffect(origin.name, dest.name) {
        loading = true
        val fetched = coroutineScope {
            val w = async { SupabaseStore.computeSingleLegRoute(origin, dest, "walking").getOrNull() }
            val b = async { SupabaseStore.computeSingleLegRoute(origin, dest, "bicycling").getOrNull() }
            val d = async { SupabaseStore.computeSingleLegRoute(origin, dest, "driving").getOrNull() }
            val t = async { SupabaseStore.computeSingleLegRoute(origin, dest, "transit").getOrNull() }
            buildMap {
                w.await()?.let { put("walking", it) }
                b.await()?.let { put("bicycling", it) }
                d.await()?.let {
                    put("driving", it)
                    put("taxi", it)
                }
                t.await()?.let { put("transit", it) }
            }
        }
        liveMetrics = fetched
        loading = false
    }

    val currentAdvice = evaluateLegTransport(origin, dest, selected, liveMetrics[selected])

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header: 交通信息 + 智能建议 pill + ✓ Confirm button
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Label("交通信息", 21, Ink, true)
                Tag("智能推荐 ${transportLabelFor(recommended)}", Mint, Pine)
                Spacer(Modifier.weight(1f))
                IconButton(
                    onClick = {
                        onSelectMode(selected)
                        onDismiss()
                    },
                    modifier = Modifier.size(36.dp).background(Wash, CircleShape),
                ) {
                    Icon(Icons.Rounded.Check, "确认", Modifier.size(20.dp), Ink)
                }
            }

            // Origin / Destination lines (起 / 终)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        Modifier.size(20.dp).background(Wash, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Label("起", 10, Gray, true) }
                    Label(origin.name, 14, Gray, lines = 1)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        Modifier.size(20.dp).background(Wash, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Label("终", 10, Gray, true) }
                    Label(dest.name, 14, Ink, true, lines = 1)
                }
            }

            // Intelligent distance warning banner when selected mode is suboptimal
            if (currentAdvice.warningMessage != null) {
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Peach)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.TipsAndUpdates, null, Modifier.size(18.dp), Red)
                    Label(currentAdvice.warningMessage, 12, Red, true, Modifier.weight(1f))
                    TextButton(
                        onClick = { selected = recommended },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    ) {
                        Text("采用推荐")
                    }
                }
            }

            // 5 Clean Transport Mode Cards (matching screenshot 3!)
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                AllTransportOptions.forEach { opt ->
                    val isSelected = selected == opt.key
                    val isRec = recommended == opt.key
                    val live = liveMetrics[opt.key]
                    val (estDist, estMin) = estimateLegMetrics(origin, dest, opt.key)
                    val dist = live?.distanceMeters?.takeIf { it > 0 } ?: estDist
                    val mins = live?.durationMinutes?.takeIf { it > 0 } ?: estMin
                    val rightText =
                        when (opt.key) {
                            "taxi" -> "${formatDistanceMeters(dist)} · 约 ${estimateTaxiFareYuan(dist)} 元"
                            "transit" ->
                                if (dist < 850) "直线约 ${formatDistanceMeters(straight)}"
                                else "${formatDistanceMeters(dist)} · ${mins} 分钟"
                            else -> "${formatDistanceMeters(dist)} · ${mins} 分钟"
                        }
                    Surface(
                        modifier =
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { selected = opt.key },
                        shape = RoundedCornerShape(16.dp),
                        color = if (isSelected) Color.White else Wash.copy(.55f),
                        border =
                            BorderStroke(
                                if (isSelected) 1.6.dp else 1.dp,
                                if (isSelected) Ink else Hairline,
                            ),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 15.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(opt.icon, null, Modifier.size(21.dp), if (isSelected) Ink else Pine)
                            Label(opt.label, 15, Ink, true)
                            if (isRec) Tag("推荐", Mint, Pine)
                            Spacer(Modifier.weight(1f))
                            Label(
                                if (loading && live == null) "$rightText…" else rightText,
                                14,
                                if (isSelected) Ink else Gray,
                                isSelected,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(2.dp))
            // Bottom Row: 现在出发 HH:mm + Primary Black Pill Navigation CTA
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Label("现在出发", 11, Gray)
                    Label(now("HH:mm"), 13, Ink, true)
                }
                val activeOpt = AllTransportOptions.firstOrNull { it.key == selected } ?: AllTransportOptions.first()
                Row(
                    Modifier.weight(1f)
                        .height(50.dp)
                        .clip(CircleShape)
                        .background(Ink)
                        .clickable {
                            onSelectMode(selected)
                            val uri =
                                Uri.parse(
                                    "geo:${dest.lat},${dest.lng}?q=${dest.lat},${dest.lng}(${Uri.encode(dest.name)})"
                                )
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                            }
                            onDismiss()
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                ) {
                    Icon(Icons.Rounded.NearMe, null, Modifier.size(18.dp), Color.White)
                    Label(activeOpt.navLabel, 15, Color.White, true)
                }
            }
        }
    }
}

fun modePolylineColor(mode: String): Int =
    when (mode) {
        "bicycling" -> 0xff0e7c7b.toInt()
        "transit" -> 0xff1e6091.toInt()
        "driving", "taxi" -> 0xffd97706.toInt()
        else -> 0xff224f40.toInt()
    }

fun buildDayMixedRouteSegments(
    dayStops: List<PlanStop>,
    defaultMode: String,
    dayRoute: LbsBatchRoute?,
): List<MapRouteSegment> {
    if (dayStops.size < 2) return emptyList()
    return (1 until dayStops.size).map { i ->
        val prev = dayStops[i - 1]
        val cur = dayStops[i]
        val effectiveMode = cur.legMode.ifBlank { defaultMode }
        val leg = dayRoute?.legs?.getOrNull(i - 1)
        val pts =
            leg?.polyline
                ?.mapNotNull { pt -> if (pt.size >= 2) LatLng(pt[0], pt[1]) else null }
                ?.takeIf { it.size >= 2 }
                ?: listOf(LatLng(prev.lat, prev.lng), LatLng(cur.lat, cur.lng))
        val width = if (effectiveMode == "walking") 10f else 13f
        MapRouteSegment(points = pts, color = modePolylineColor(effectiveMode), width = width)
    }
}

fun buildOverviewRouteSegments(
    plan: Plan,
    defaultMode: String,
    s: Studio,
): List<MapRouteSegment> {
    val totalDays = plan.days.coerceAtLeast(1)
    return (0 until totalDays).mapNotNull { dIdx ->
        val list = plan.stopsForDay(dIdx)
        if (list.size < 2) return@mapNotNull null
        val cached = s.routeCache[s.routeKey(list, defaultMode)]
        val pts =
            cached?.combinedPolyline
                ?.mapNotNull { pt -> if (pt.size >= 2) LatLng(pt[0], pt[1]) else null }
                ?.takeIf { it.size >= 2 }
                ?: list.map { LatLng(it.lat, it.lng) }
        MapRouteSegment(
            points = pts,
            color = DayPinColors[dIdx % DayPinColors.size],
            width = 11f,
        )
    }
}

fun buildPlanDayBadges(
    plan: Plan,
    defaultMode: String,
    s: Studio,
): List<MapDayBadge> {
    val totalDays = plan.days.coerceAtLeast(1)
    return (0 until totalDays).mapNotNull { dIdx ->
        val list = plan.stopsForDay(dIdx)
        if (list.isEmpty()) return@mapNotNull null
        val cached = s.routeCache[s.routeKey(list, defaultMode)]
        val totalMeters =
            cached?.totalDistanceMeters?.takeIf { it > 0 }
                ?: if (list.size >= 2) {
                    (1 until list.size).sumOf { i ->
                        (haversineMeters(list[i - 1].lat, list[i - 1].lng, list[i].lat, list[i].lng) * 1.25).toInt()
                    }
                } else 0
        val distText =
            when {
                totalMeters >= 1000 -> String.format(java.util.Locale.US, "%.1f公里", totalMeters / 1000.0)
                totalMeters > 0 -> "${totalMeters}米"
                else -> "${list.size}站"
            }
        val avgLat = list.map { it.lat }.average() + (dIdx % 3 - 1) * 0.0012
        val avgLng = list.map { it.lng }.average() + (dIdx % 2) * 0.0012
        MapDayBadge(
            dayNumber = dIdx + 1,
            title = "DAY ${dIdx + 1}",
            subtitle = distText,
            color = DayPinColors[dIdx % DayPinColors.size],
            lat = avgLat,
            lng = avgLng,
        )
    }
}

@Composable
fun FocusedStopMapCard(
    stop: PlanStop,
    dayLabel: String,
    onEditNote: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val timeText =
        if (stop.startTime.isNotBlank() && stop.endTime.isNotBlank()) "${stop.startTime}–${stop.endTime}"
        else dayLabel
    Row(
        Modifier.fillMaxWidth()
            .shadow(6.dp, RoundedCornerShape(16.dp), ambientColor = Color.Black.copy(.14f))
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Photo(
            drawableForKey(stop.coverKey),
            Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Label(stop.name, 14, Ink, true, Modifier.weight(1f, fill = false), 1)
                if (stop.booked) Tag("已约", Mint, Pine)
            }
            Label(
                buildString {
                    append(timeText)
                    if (stop.address.isNotBlank()) append(" · ${stop.address}")
                },
                11,
                Gray,
                lines = 1,
            )
        }
        if (onEditNote != null) {
            Box(
                Modifier.clip(CircleShape)
                    .background(Wash)
                    .clickable(onClick = onEditNote)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Label("便签", 12, Ink, true)
            }
        }
        Row(
            Modifier.clip(CircleShape)
                .background(Pine)
                .clickable {
                    val uri =
                        Uri.parse(
                            "geo:${stop.lat},${stop.lng}?q=${stop.lat},${stop.lng}(${Uri.encode(stop.name)})"
                        )
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                }
                .padding(horizontal = 11.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(Icons.Rounded.NearMe, null, Modifier.size(14.dp), Color.White)
            Label("导航", 12, Color.White, true)
        }
        IconButton(onDismiss, Modifier.size(28.dp)) {
            Icon(Icons.Rounded.Close, "关闭卡片", Modifier.size(16.dp), Gray)
        }
    }
}
